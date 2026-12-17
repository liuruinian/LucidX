package com.lucidx.auth.bff;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.auth.config.LxAuthProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BFF 内部令牌过滤器")
class LxBffInternalTokenFilterTest {

    @Test
    void shouldRejectMissingOrWrongInternalToken() throws Exception {
        LxAuthProperties properties = new LxAuthProperties();
        properties.setInternalToken("internal-secret");
        LxBffInternalTokenFilter filter = new LxBffInternalTokenFilter(properties, new ObjectMapper());

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/bff/authorize");
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(401);

        request.addHeader("X-Lx-Internal-Token", "wrong");
        response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    void shouldAllowValidInternalTokenAndSkipOtherPaths() throws Exception {
        LxAuthProperties properties = new LxAuthProperties();
        properties.setInternalToken("internal-secret");
        LxBffInternalTokenFilter filter = new LxBffInternalTokenFilter(properties, new ObjectMapper());
        MockFilterChain chain = new MockFilterChain();

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/bff/authorize");
        request.addHeader("X-Lx-Internal-Token", "internal-secret");
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        assertThat(chain.getRequest()).isNotNull();

        MockHttpServletRequest other = new MockHttpServletRequest("GET", "/oauth2/jwks");
        filter.doFilter(other, new MockHttpServletResponse(), new MockFilterChain());
        assertThat(other.getAttribute("oncePerRequestFilter.skip")).isNull();
    }
}
