package com.lucidx.system.infrastructure.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.core.context.TraceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 内部接口鉴权：默认拒绝、令牌正确才放行、比较不泄露、路径只保护 /internal/**。
 */
@DisplayName("内部接口鉴权过滤器")
class InternalTokenFilterTest {

    private static final String TOKEN = java.util.UUID.randomUUID().toString();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private InternalApiProperties properties;
    private InternalTokenFilter filter;

    private static MockHttpServletRequest internalRequest(String uri, String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        if (token != null) {
            request.addHeader("X-Lx-Internal-Token", token);
        }
        return request;
    }

    @BeforeEach
    void setUp() {
        properties = new InternalApiProperties();
        properties.setToken(TOKEN);
        filter = new InternalTokenFilter(properties, objectMapper);
    }

    @Test
    @DisplayName("非内部路径不校验，直接放行")
    void nonInternalPathShouldPassThrough() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/system/user/page");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest()).as("未放行到后续过滤器").isNotNull();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("内部路径缺少令牌：401 + 统一响应体")
    void missingTokenShouldBeRejected() throws Exception {
        MockHttpServletResponse response = invoke("/internal/system/user/auth", null);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentType()).contains("application/json");
        JsonNode body = objectMapper.readTree(response.getContentAsString());
        assertThat(body.get("code").asInt()).isEqualTo(401);
        assertThat(body.get("msg").asText()).contains("内部接口凭证无效");
    }

    @Test
    @DisplayName("令牌错误：401")
    void wrongTokenShouldBeRejected() throws Exception {
        assertThat(invoke("/internal/system/tenant/by-code", "not-the-token").getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("令牌正确：放行到后续过滤器")
    void correctTokenShouldPass() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletRequest request = internalRequest("/internal/system/permission/snapshot", TOKEN);

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("未配置令牌时失败关闭：带了任意令牌也拒绝")
    void blankConfiguredTokenShouldFailClosed() throws Exception {
        properties.setToken(null);
        assertThat(invoke("/internal/system/user/auth", TOKEN).getStatus()).isEqualTo(401);

        properties.setToken("   ");
        assertThat(invoke("/internal/system/user/auth", TOKEN).getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("存在 contextPath 时按 servlet path 判断，不会误放行")
    void contextPathShouldBeStrippedBeforeMatching() throws Exception {
        MockHttpServletRequest request = internalRequest("/api/internal/system/user/auth", null);
        request.setContextPath("/api");

        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);

        assertThat(chain.getRequest()).as("剥掉 contextPath 后应判定为内部路径").isNull();
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("拒绝时回填 traceId，便于对应日志")
    void rejectionShouldCarryTraceId() throws Exception {
        TraceContext.set("trace-abc-123");
        try {
            MockHttpServletResponse response = invoke("/internal/system/user/auth", null);
            JsonNode body = objectMapper.readTree(response.getContentAsString());
            assertThat(body.get("traceId").asText()).isEqualTo("trace-abc-123");
        } finally {
            TraceContext.clear();
        }
    }

    private MockHttpServletResponse invoke(String uri, String token) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(internalRequest(uri, token), response, new MockFilterChain());
        return response;
    }
}
