package com.lucidx.auth.password;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 密码模式请求转换：只有 grant_type=password 才接管，参数原样带进授权令牌。
 */
@DisplayName("密码模式请求转换")
class LxPasswordGrantAuthenticationConverterTest {

    private final LxPasswordGrantAuthenticationConverter converter = new LxPasswordGrantAuthenticationConverter();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("grant_type=password：解析 tenant_code / username / password / scope")
    void shouldParsePasswordGrant() {
        LoginAsClient();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oauth2/token");
        request.addParameter("grant_type", "password");
        request.addParameter("tenant_code", "acme");
        request.addParameter("username", "alice");
        request.addParameter("password", "Passw0rd!");
        request.addParameter("scope", "api profile");

        Authentication converted = converter.convert(request);

        assertThat(converted).isInstanceOf(LxPasswordGrantAuthenticationToken.class);
        LxPasswordGrantAuthenticationToken token = (LxPasswordGrantAuthenticationToken) converted;
        assertThat(token.getGrantType()).isEqualTo(LxPasswordGrantAuthenticationToken.PASSWORD_GRANT_TYPE);
        assertThat(token.getAdditionalParameters())
                .containsEntry("tenant_code", "acme")
                .containsEntry("username", "alice")
                .containsEntry("password", "Passw0rd!")
                .containsEntry("scopes", Set.of("api", "profile"));
    }

    @Test
    @DisplayName("多个 scope 参数相加；空 scope 保持空集合（由提供者回落到客户端注册值）")
    void shouldMergeScopes() {
        LoginAsClient();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oauth2/token");
        request.addParameter("grant_type", "password");
        request.addParameter("scope", "api");
        request.addParameter("scope", "profile");

        assertThat(((LxPasswordGrantAuthenticationToken) converter.convert(request))
                .getAdditionalParameters().get("scopes")).isEqualTo(Set.of("api", "profile"));

        MockHttpServletRequest noScope = new MockHttpServletRequest("POST", "/oauth2/token");
        noScope.addParameter("grant_type", "password");
        assertThat(((LxPasswordGrantAuthenticationToken) converter.convert(noScope))
                .getAdditionalParameters().get("scopes")).isEqualTo(Set.of());
    }

    @Test
    @DisplayName("其他 grant_type 不接管（返回 null，交给 SAS 内置转换器）")
    void shouldIgnoreOtherGrantTypes() {
        LoginAsClient();
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oauth2/token");
        request.addParameter("grant_type", "client_credentials");

        assertThat(converter.convert(request)).isNull();
    }

    private static void LoginAsClient() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("lucidx-web", null, java.util.List.of()));
    }
}
