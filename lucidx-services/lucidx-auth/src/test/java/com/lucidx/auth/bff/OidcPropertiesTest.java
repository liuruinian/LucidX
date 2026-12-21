package com.lucidx.auth.bff;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("OIDC 受控租户配置")
class OidcPropertiesTest {

    private static OidcProperties.Provider provider(String tenant, String issuer, String authorization,
                                                    String token, String jwks, String redirect, String clientId, String clientSecret) {
        return new OidcProperties.Provider(URI.create(issuer), URI.create(authorization), URI.create(token),
            URI.create(jwks), URI.create(redirect), clientId, clientSecret);
    }

    private static OidcProperties.Provider valid(String tenant) {
        return provider(tenant, "https://idp.example.com", "https://idp.example.com/authorize",
            "https://idp.example.com/token", "https://idp.example.com/jwks",
            "https://app.example.com/bff/auth/oidc/callback/" + tenant, "client-id", "client-secret");
    }

    @Test
    @DisplayName("未配置租户时为空配置；合法配置按租户保存且不泄露 client secret")
    void shouldAcceptValidConfiguration() {
        assertThat(new OidcProperties(null).tenants()).isEmpty();

        var properties = new OidcProperties(Map.of("acme", valid("acme")));
        assertThat(properties.tenants()).containsOnlyKeys("acme");
        assertThat(properties.tenants().get("acme").issuer()).isEqualTo(URI.create("https://idp.example.com"));
        assertThat(properties.tenants().get("acme").toString())
            .contains("https://idp.example.com")
            .doesNotContain("client-secret");
    }

    @Test
    @DisplayName("租户编码非法或身份源缺失被拒绝")
    void shouldRejectInvalidTenantEntry() {
        for (String tenant : new String[]{"Acme", "-acme", "_acme", "acme corp", "", "a".repeat(65)}) {
            Map<String, OidcProperties.Provider> tenants = new HashMap<>();
            tenants.put(tenant, valid("acme"));
            assertThatThrownBy(() -> new OidcProperties(tenants))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("租户编码");
        }
        Map<String, OidcProperties.Provider> nullProvider = new HashMap<>();
        nullProvider.put("acme", null);
        assertThatThrownBy(() -> new OidcProperties(nullProvider))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("身份源配置缺失");
    }

    @Test
    @DisplayName("回调路径必须与租户一一对应，防止跨租户复用回调")
    void shouldRequireTenantSpecificCallbackPath() {
        var wrongTenant = provider("acme", "https://idp.example.com", "https://idp.example.com/authorize",
            "https://idp.example.com/token", "https://idp.example.com/jwks",
            "https://app.example.com/bff/auth/oidc/callback/other", "client-id", "client-secret");
        assertThatThrownBy(() -> new OidcProperties(Map.of("acme", wrongTenant)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("回调路径");

        assertThatThrownBy(() -> new OidcProperties.Provider(URI.create("https://idp.example.com"),
            URI.create("https://idp.example.com/authorize"), URI.create("https://idp.example.com/token"),
            URI.create("https://idp.example.com/jwks"), null, "client-id", "client-secret"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("HTTPS");
    }

    @Test
    @DisplayName("所有端点必须是固定 HTTPS URI，禁止凭据、查询与片段")
    void shouldRequireFixedHttpsEndpoints() {
        var base = valid("acme");
        URI legacy = URI.create("http://idp.example.com/token");
        assertThatThrownBy(() -> new OidcProperties.Provider(base.issuer(), base.authorizationUri(), legacy,
            base.jwksUri(), base.redirectUri(), "client-id", "client-secret"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("HTTPS");

        for (String bad : new String[]{
            "https://user:" + java.util.UUID.randomUUID() + "@idp.example.com/token",
            "https://idp.example.com/token?debug=1",
            "https://idp.example.com/token#frag",
            "https:///token"
        }) {
            assertThatThrownBy(() -> new OidcProperties.Provider(base.issuer(), base.authorizationUri(),
                URI.create(bad), base.jwksUri(), base.redirectUri(), "client-id", "client-secret"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("HTTPS");
        }

        assertThatThrownBy(() -> new OidcProperties.Provider(null, base.authorizationUri(), base.tokenUri(),
            base.jwksUri(), base.redirectUri(), "client-id", "client-secret"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("HTTPS");
    }

    @Test
    @DisplayName("客户端凭据不能为空")
    void shouldRequireClientCredentials() {
        var base = valid("acme");
        for (String blank : new String[]{null, "", "   "}) {
            assertThatThrownBy(() -> new OidcProperties.Provider(base.issuer(), base.authorizationUri(),
                base.tokenUri(), base.jwksUri(), base.redirectUri(), blank, "client-secret"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("客户端凭据缺失");
            assertThatThrownBy(() -> new OidcProperties.Provider(base.issuer(), base.authorizationUri(),
                base.tokenUri(), base.jwksUri(), base.redirectUri(), "client-id", blank))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("客户端凭据缺失");
        }
    }
}
