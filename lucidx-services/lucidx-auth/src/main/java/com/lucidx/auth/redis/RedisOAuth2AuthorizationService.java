package com.lucidx.auth.redis;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.jackson2.SecurityJackson2Modules;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.jackson2.OAuth2AuthorizationServerJackson2Module;
import org.springframework.security.oauth2.server.authorization.settings.OAuth2TokenFormat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基于 Redis 的授权记录存储。
 *
 * <p>为什么不用「直接 {@code ObjectMapper.writeValueAsString(OAuth2Authorization)}」：
 * SAS 的 Jackson 模块没有为 {@code OAuth2Authorization} 提供反序列化 mixin（官方 JDBC 实现也是逐列读写后重建），
 * 直接反序列化会落到类型白名单校验失败。这里把授权记录拆成「元数据 + 属性 JSON + 令牌三元组」显式存取，
 * 重建时通过 {@link RegisteredClientRepository} 取回客户端。</p>
 *
 * <p>token → id 二级索引：刷新/撤销/内省都按令牌值查；索引与授权记录同 TTL。</p>
 */
public class RedisOAuth2AuthorizationService implements OAuth2AuthorizationService {

    private static final String KEY_PREFIX = "lucidx:oauth2:authorization:";
    private static final String TOKEN_INDEX_PREFIX = "lucidx:oauth2:token:";

    /** 与密码模式令牌中的常量一致：存放 JWT 自定义 claims 的属性名 */
    private static final String CLAIMS_ATTRIBUTE = "lx_claims";

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final StringRedisTemplate redis;
    private final RegisteredClientRepository registeredClientRepository;
    /** 授权属性序列化：带 Spring Security 模块（principal 等安全类型需要） */
    private final ObjectMapper objectMapper;
    /** 外层文档的序列化：纯 Jackson。安全模块启用了类型包装，
     * 读写普通 Map（时间戳、scope 列表）会被它的白名单校验拦下 */
    private final ObjectMapper envelopeMapper = new ObjectMapper();

    public RedisOAuth2AuthorizationService(StringRedisTemplate redis,
                                           RegisteredClientRepository registeredClientRepository) {
        this.redis = redis;
        this.registeredClientRepository = registeredClientRepository;
        this.objectMapper = createObjectMapper();
    }

    private static ObjectMapper createObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        ClassLoader classLoader = RedisOAuth2AuthorizationService.class.getClassLoader();
        mapper.registerModules(SecurityJackson2Modules.getModules(classLoader));
        mapper.registerModule(new OAuth2AuthorizationServerJackson2Module());
        return mapper;
    }

    @Override
    public void save(OAuth2Authorization authorization) {
        Duration ttl = ttlOf(authorization);
        redis.opsForValue().set(KEY_PREFIX + authorization.getId(), encode(authorization), ttl);
        for (String token : tokenValuesOf(authorization)) {
            redis.opsForValue().set(TOKEN_INDEX_PREFIX + token, authorization.getId(), ttl);
        }
    }

    @Override
    public void remove(OAuth2Authorization authorization) {
        redis.delete(KEY_PREFIX + authorization.getId());
        tokenValuesOf(authorization).forEach(token -> redis.delete(TOKEN_INDEX_PREFIX + token));
    }

    @Override
    public OAuth2Authorization findById(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        String json = redis.opsForValue().get(KEY_PREFIX + id);
        return json == null ? null : decode(json);
    }

    @Override
    public OAuth2Authorization findByToken(String token, OAuth2TokenType tokenType) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String authorizationId = redis.opsForValue().get(TOKEN_INDEX_PREFIX + token);
        if (authorizationId == null) {
            return null;
        }
        OAuth2Authorization authorization = findById(authorizationId);
        // 索引可能因并发保存/删除残留：回查确认令牌确实还在这份授权里
        if (authorization == null || !tokenValuesOf(authorization).contains(token)) {
            return null;
        }
        return authorization;
    }

    private String encode(OAuth2Authorization authorization) {
        Map<String, Object> doc = new LinkedHashMap<>();
        doc.put("id", authorization.getId());
        doc.put("registeredClientId", authorization.getRegisteredClientId());
        doc.put("principalName", authorization.getPrincipalName());
        doc.put("grantType", authorization.getAuthorizationGrantType().getValue());
        doc.put("authorizedScopes", new ArrayList<>(authorization.getAuthorizedScopes()));
        // lx_claims 单独用普通 Jackson 存：安全模块的白名单不包含 Long，
        // 而我们 claims 里 tenant_id / tsv 都是数值，混在属性里会反序列化失败
        Map<String, Object> attributes = new LinkedHashMap<>(authorization.getAttributes());
        Object lxClaims = attributes.remove(CLAIMS_ATTRIBUTE);
        if (lxClaims != null) {
            doc.put("lxClaims", lxClaims);
        }
        try {
            doc.put("attributes", objectMapper.writeValueAsString(attributes));
        } catch (Exception e) {
            throw new IllegalStateException("序列化授权属性失败", e);
        }
        OAuth2Authorization.Token<OAuth2AccessToken> accessToken =
                authorization.getToken(OAuth2AccessToken.class);
        if (accessToken != null) {
            OAuth2AccessToken token = accessToken.getToken();
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("value", token.getTokenValue());
            map.put("issuedAt", epochMilli(token.getIssuedAt()));
            map.put("expiresAt", epochMilli(token.getExpiresAt()));
            map.put("scopes", new ArrayList<>(token.getScopes()));
            map.put("tokenFormat", token.getTokenType() == null ? null
                    : OAuth2TokenFormat.SELF_CONTAINED.getValue());
            doc.put("accessToken", map);
        }
        OAuth2Authorization.Token<OAuth2RefreshToken> refreshToken =
                authorization.getToken(OAuth2RefreshToken.class);
        if (refreshToken != null) {
            doc.put("refreshToken", tokenMap(refreshToken.getToken().getTokenValue(),
                    refreshToken.getToken().getIssuedAt(), refreshToken.getToken().getExpiresAt()));
        }
        OAuth2Authorization.Token<OAuth2AuthorizationCode> code =
                authorization.getToken(OAuth2AuthorizationCode.class);
        if (code != null) {
            doc.put("authorizationCode", tokenMap(code.getToken().getTokenValue(),
                    code.getToken().getIssuedAt(), code.getToken().getExpiresAt()));
        }
        try {
            return envelopeMapper.writeValueAsString(doc);
        } catch (Exception e) {
            throw new IllegalStateException("序列化授权记录失败", e);
        }
    }

    @SuppressWarnings("unchecked")
    private OAuth2Authorization decode(String json) {
        try {
            Map<String, Object> doc = envelopeMapper.readValue(json, MAP_TYPE);
            String registeredClientId = (String) doc.get("registeredClientId");
            RegisteredClient registeredClient = registeredClientRepository.findById(registeredClientId);
            if (registeredClient == null) {
                // 客户端被删后旧授权记录直接作废，而不是抛异常让 token 端点 500
                return null;
            }
            OAuth2Authorization.Builder builder = OAuth2Authorization.withRegisteredClient(registeredClient)
                    .id((String) doc.get("id"))
                    .principalName((String) doc.get("principalName"))
                    .authorizationGrantType(new AuthorizationGrantType((String) doc.get("grantType")))
                    .authorizedScopes(new java.util.LinkedHashSet<>((List<String>) doc.getOrDefault(
                            "authorizedScopes", List.of())));
            String attributesJson = (String) doc.get("attributes");
            if (attributesJson != null) {
                Map<String, Object> attributes = objectMapper.readValue(attributesJson, MAP_TYPE);
                attributes.forEach(builder::attribute);
            }
            Object lxClaims = doc.get("lxClaims");
            if (lxClaims instanceof Map<?, ?> claims) {
                builder.attribute(CLAIMS_ATTRIBUTE, claims);
            }
            Map<String, Object> access = (Map<String, Object>) doc.get("accessToken");
            if (access != null) {
                OAuth2AccessToken token = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
                        (String) access.get("value"), instant(access.get("issuedAt")), instant(access.get("expiresAt")),
                        new java.util.LinkedHashSet<>((List<String>) access.getOrDefault("scopes", List.of())));
                builder.token(token);
            }
            Map<String, Object> refresh = (Map<String, Object>) doc.get("refreshToken");
            if (refresh != null) {
                builder.refreshToken(new OAuth2RefreshToken((String) refresh.get("value"),
                        instant(refresh.get("issuedAt")), instant(refresh.get("expiresAt"))));
            }
            Map<String, Object> code = (Map<String, Object>) doc.get("authorizationCode");
            if (code != null) {
                builder.token(new OAuth2AuthorizationCode((String) code.get("value"),
                        instant(code.get("issuedAt")), instant(code.get("expiresAt"))));
            }
            return builder.build();
        } catch (Exception e) {
            throw new IllegalStateException("反序列化授权记录失败", e);
        }
    }

    private static Map<String, Object> tokenMap(String value, Instant issuedAt, Instant expiresAt) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("value", value);
        map.put("issuedAt", epochMilli(issuedAt));
        map.put("expiresAt", epochMilli(expiresAt));
        return map;
    }

    private static Long epochMilli(Instant instant) {
        return instant == null ? null : instant.toEpochMilli();
    }

    private static Instant instant(Object epochMilli) {
        if (epochMilli instanceof Number number) {
            return Instant.ofEpochMilli(number.longValue());
        }
        return null;
    }

    private static List<String> tokenValuesOf(OAuth2Authorization authorization) {
        List<String> values = new ArrayList<>(3);
        OAuth2Authorization.Token<OAuth2AuthorizationCode> code =
                authorization.getToken(OAuth2AuthorizationCode.class);
        if (code != null) {
            values.add(code.getToken().getTokenValue());
        }
        OAuth2Authorization.Token<OAuth2AccessToken> accessToken =
                authorization.getToken(OAuth2AccessToken.class);
        if (accessToken != null) {
            values.add(accessToken.getToken().getTokenValue());
        }
        OAuth2Authorization.Token<OAuth2RefreshToken> refreshToken =
                authorization.getToken(OAuth2RefreshToken.class);
        if (refreshToken != null) {
            values.add(refreshToken.getToken().getTokenValue());
        }
        return values;
    }

    /** 授权记录至少活到最长有效期的那个令牌过期，再加 1 小时容错 */
    private static Duration ttlOf(OAuth2Authorization authorization) {
        Instant latest = null;
        OAuth2Authorization.Token<OAuth2AccessToken> accessToken =
                authorization.getToken(OAuth2AccessToken.class);
        if (accessToken != null && accessToken.getToken().getExpiresAt() != null) {
            latest = accessToken.getToken().getExpiresAt();
        }
        OAuth2Authorization.Token<OAuth2RefreshToken> refreshToken =
                authorization.getToken(OAuth2RefreshToken.class);
        if (refreshToken != null && refreshToken.getToken().getExpiresAt() != null
                && (latest == null || refreshToken.getToken().getExpiresAt().isAfter(latest))) {
            latest = refreshToken.getToken().getExpiresAt();
        }
        if (latest == null) {
            return Duration.ofHours(24);
        }
        Duration remaining = Duration.between(Instant.now(), latest);
        return remaining.isNegative() ? Duration.ofMinutes(5) : remaining.plusHours(1);
    }
}
