package com.lucidx.gateway.auth;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;

import com.github.benmanes.caffeine.cache.Cache;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.gateway.ratelimit.LxTenantKeyResolver;

/**
 * 网关鉴权过滤器：JWT 验签 + 黑名单校验 + 内部路径封禁。
 *
 * <p>为什么网关要验签：下游每个服务都要验一次，非法令牌会先打满网络与后端线程池才被拒；
 * 在入口一次性拒掉，下游的验签只剩防「绕过网关直连」的兜底作用。</p>
 *
 * <p>验签结果 Caffeine 缓存 60 秒：JWT 解析与 JWKS 查找按请求重复做没有意义；
 * 撤销（登出/踢下线）走 Redis 黑名单，每次都查，不依赖缓存过期。</p>
 */
public class LxGatewayAuthFilter implements WebFilter, Ordered {

    /**
     * 越早越好：在路由转发前拒绝非法请求
     */
    public static final int ORDER = -100;
    private static final Pattern ID = Pattern.compile("[1-9][0-9]{0,18}");
    private static final String BEARER_PREFIX = "Bearer ";

    private final List<String> publicPaths;
    private final ReactiveJwtDecoder jwtDecoder;
    private final LxTokenBlacklist blacklist;
    private final Cache<String, Jwt> jwtCache;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public LxGatewayAuthFilter(List<String> publicPaths, ReactiveJwtDecoder jwtDecoder,
                               LxTokenBlacklist blacklist, Cache<String, Jwt> jwtCache) {
        this.publicPaths = List.copyOf(publicPaths);
        this.jwtDecoder = jwtDecoder;
        this.blacklist = blacklist;
        this.jwtCache = jwtCache;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getPath().value();
        // 内部接口不对公网暴露：网关不配置 /internal/** 路由，这里再显式拦一层，返回 404 不暴露存在性
        if (path.equals("/internal") || path.startsWith("/internal/")) {
            return reject(exchange, HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, "资源不存在");
        }
        if (isPublic(path)) {
            return chain.filter(exchange);
        }
        String authorization = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.startsWith(BEARER_PREFIX)) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, "未认证或凭证已失效");
        }
        String token = authorization.substring(BEARER_PREFIX.length()).trim();
        if (token.isEmpty()) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, "未认证或凭证已失效");
        }

        return verify(token).flatMap(decision -> forwardOrReject(exchange, chain, decision));
    }

    private Mono<Decision> verify(String token) {
        String key = cacheKey(token);
        Decision invalid = new Decision(null, Status.INVALID);
        Decision unavailable = new Decision(null, Status.UNAVAILABLE);
        var decoded = Mono.defer(() -> jwtDecoder.decode(token))
            .doOnNext(jwt -> jwtCache.put(key, jwt));

        return Mono.defer(() -> Mono.justOrEmpty(jwtCache.getIfPresent(key)))
            .switchIfEmpty(decoded)
            .filter(this::validIdentity)
            .flatMap(this::revocationStatus)
            .defaultIfEmpty(invalid)
            .onErrorReturn(JwtException.class, invalid)
            .onErrorReturn(IllegalArgumentException.class, invalid)
            .onErrorReturn(unavailable);
    }

    private Mono<Void> forwardOrReject(ServerWebExchange exchange, WebFilterChain chain, Decision decision) {
        return switch (decision.status()) {
            case INVALID -> reject(exchange, HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, "凭证无效或已过期");
            case REVOKED -> reject(exchange, HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, "凭证已失效，请重新登录");
            case UNAVAILABLE -> {
                exchange.getResponse().getHeaders().set(HttpHeaders.RETRY_AFTER, "1");
                yield reject(exchange, HttpStatus.SERVICE_UNAVAILABLE, ErrorCode.REMOTE_CALL_FAILED, "鉴权服务暂不可用");
            }
            case ALLOWED -> {
                Jwt jwt = decision.jwt();
                String tenant = jwt.getClaimAsString(LxConstants.CLAIM_TENANT_ID);
                LxTenantKeyResolver.authenticated(exchange, tenant, jwt.getSubject());
                String code = jwt.getClaimAsString(LxConstants.CLAIM_TENANT_CODE);
                if (TraceContext.isSafe(code)) {
                    exchange.getAttributes().put(TraceContext.VERIFIED_TENANT_ATTRIBUTE, code);
                }
                yield chain.filter(exchange);
            }
        };
    }

    private Mono<Decision> revocationStatus(Jwt jwt) {
        Decision unavailable = new Decision(jwt, Status.UNAVAILABLE);
        return Mono.defer(() -> blacklist.isBlacklisted(jwt.getId()))
            .timeout(Duration.ofSeconds(2))
            .map(blocked -> new Decision(jwt, blocked ? Status.REVOKED : Status.ALLOWED))
            .defaultIfEmpty(unavailable)
            .onErrorReturn(unavailable);
    }

    private boolean validIdentity(Jwt jwt) {
        // 命中缓存时仍严格检查 exp。机器令牌没有用户身份，独占一个命名空间。
        if (jwt.getId() == null || jwt.getId().isBlank() || jwt.getSubject() == null
            || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(Instant.now())) {
            return false;
        }
        String tenant = jwt.getClaimAsString(LxConstants.CLAIM_TENANT_ID);
        if (tenant == null) {
            return "lucidx-service".equals(jwt.getSubject()) && jwt.getAudience() != null
                && jwt.getAudience().contains(jwt.getSubject());
        }
        return ID.matcher(tenant).matches() && ID.matcher(jwt.getSubject()).matches()
            && Long.parseLong(tenant) > 0 && Long.parseLong(jwt.getSubject()) > 0;
    }

    private String cacheKey(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private boolean isPublic(String path) {
        return publicPaths.stream().anyMatch(pattern -> pathMatcher.match(pattern, path));
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, ErrorCode code, String msg) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        // 手拼 JSON 而不依赖 ObjectMapper：网关不引 web starter，少一层依赖与配置差异
        byte[] bytes = ("{\"code\":" + code.getCode() + ",\"msg\":\"" + msg + "\",\"success\":false}")
            .getBytes(StandardCharsets.UTF_8);
        response.getHeaders().setContentLength(bytes.length);
        return response.writeWith(Mono.just(response.bufferFactory().wrap(bytes)));
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    private enum Status { ALLOWED, INVALID, REVOKED, UNAVAILABLE }

    private record Decision(Jwt jwt, Status status) {
    }
}
