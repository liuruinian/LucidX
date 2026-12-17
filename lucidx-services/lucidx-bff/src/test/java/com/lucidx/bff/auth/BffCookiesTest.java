package com.lucidx.bff.auth;

import com.lucidx.bff.config.LxBffProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseCookie;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BFF Cookie 属性")
class BffCookiesTest {

    @Test
    void productionSessionCookieShouldUseHostPrefixAndHardeningFlags() {
        LxBffProperties properties = new LxBffProperties();
        properties.setCookieSecure(true);
        properties.setSessionCookieName("__Host-lx_session");
        ResponseCookie cookie = BffCookies.sessionCookie(properties, "session", 3600);
        assertThat(cookie.getName()).isEqualTo("__Host-lx_session");
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("Lax");
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getDomain()).isNull();
    }

    @Test
    void csrfCookieShouldBeReadableButScopedToAuthEndpoints() {
        LxBffProperties properties = new LxBffProperties();
        ResponseCookie cookie = BffCookies.csrfCookie(properties, "csrf");
        assertThat(cookie.isHttpOnly()).isFalse();
        assertThat(cookie.getPath()).isEqualTo("/bff/auth");
        assertThat(cookie.getMaxAge().toMinutes()).isEqualTo(15);
    }
}
