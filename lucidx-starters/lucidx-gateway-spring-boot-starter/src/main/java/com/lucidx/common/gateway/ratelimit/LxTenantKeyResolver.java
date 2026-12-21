package com.lucidx.common.gateway.ratelimit;
import io.netty.util.NetUtil;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import com.lucidx.common.core.net.ForwardedClient;
import com.lucidx.common.gateway.property.LxGatewayProperties;

/** WebFilter 验签后写入的身份只保存在 exchange 中，不接受客户端传入的标识。 */
public class LxTenantKeyResolver implements KeyResolver {
    public static final String ANONYMOUS_KEY = "anonymous";
    private static final String IDENTITY = LxTenantKeyResolver.class.getName() + ".identity";
    private final LxGatewayProperties properties;

    private record Identity(String tenant, String bucket) {}

    public LxTenantKeyResolver(LxGatewayProperties properties) {
        this.properties = properties;
    }

    public static void authenticated(ServerWebExchange exchange, String tenant, String subject) {
        var bucket = tenant == null ? "client:" + subject : "tenant:" + tenant + ":user:" + subject;
        exchange.getAttributes().put(IDENTITY, new Identity(tenant, bucket));
    }

    public static String verifiedTenant(ServerWebExchange exchange) {
        Identity identity = exchange.getAttribute(IDENTITY);
        return identity == null ? null : identity.tenant();
    }

    @Override
    public Mono<String> resolve(ServerWebExchange exchange) {
        Identity identity = exchange.getAttribute(IDENTITY);
        return Mono.just(identity == null ? clientAddress(exchange) : identity.bucket());
    }

    private String clientAddress(ServerWebExchange exchange) {
        var request = exchange.getRequest();
        String address = ForwardedClient.address(request.getRemoteAddress(), request.getHeaders().get("X-Forwarded-For"),
            properties.getTrustedProxies(), NetUtil::createInetAddressFromIpAddressString, ANONYMOUS_KEY);
        return ANONYMOUS_KEY.equals(address) ? address : "ip:" + address;
    }
}
