package com.lucidx.auth.bff;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.util.Map;

/**
 * 受控租户 OIDC 身份源配置：租户 -> 固定 HTTPS issuer / 端点 / client 凭据。
 *
 * <p>身份源只能由部署配置显式声明，运行期不接受任意 issuer URL；回调路径必须与租户一一对应，
 * 防止把某一租户的身份源回调复用到另一租户。</p>
 */
@ConfigurationProperties("lucidx.auth.oidc")
public record OidcProperties(Map<String, Provider> tenants) {

    public OidcProperties {
        if (tenants == null) {
            tenants = Map.of();
        } else {
            tenants.forEach((tenant, provider) -> {
                if (tenant == null || !tenant.matches("[a-z0-9][a-z0-9_-]{0,63}")) {
                    throw new IllegalArgumentException("OIDC 租户编码必须为小写租户标识");
                }
                if (provider == null) {
                    throw new IllegalArgumentException("OIDC 身份源配置缺失: " + tenant);
                }
                String expectedPath = "/bff/auth/oidc/callback/" + tenant;
                if (provider.redirectUri() == null || !expectedPath.equals(provider.redirectUri().getPath())) {
                    throw new IllegalArgumentException("OIDC 租户与回调路径必须一致");
                }
            });
            tenants = Map.copyOf(tenants);
        }
    }

    public record Provider(URI issuer, URI authorizationUri, URI tokenUri, URI jwksUri,
                           URI redirectUri, String clientId, String clientSecret) {
        public Provider {
            for (URI uri : new URI[]{issuer, authorizationUri, tokenUri, jwksUri, redirectUri}) {
                if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getFragment() != null || uri.getQuery() != null) {
                    throw new IllegalArgumentException("OIDC 配置需要固定的 HTTPS 端点");
                }
            }
            if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()) {
                throw new IllegalArgumentException("OIDC 客户端凭据缺失");
            }
        }

        @Override
        public String toString() {
            return "OidcProvider[issuer=" + issuer + "]";
        }
    }
}
