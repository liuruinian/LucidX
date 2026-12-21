package com.lucidx.common.web.filter;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.lucidx.common.web.property.LxWebProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("XSS 过滤器")
class XssFilterTest {

	@Test
	void servletNullAndMultiValueContractsArePreserved() {
		MockHttpServletRequest original = new MockHttpServletRequest("GET", "/demo");
		XssRequestWrapper wrapped = new XssRequestWrapper(original);
		assertThat(wrapped.getParameterValues("missing")).isNull();
		original.setParameter("many", new String[]{"<", "&"});

		String[] escaped = wrapped.getParameterValues("many");
		assertThat(escaped).containsExactly("&lt;", "&amp;");
		escaped[0] = "modified";
		assertThat(original.getParameterValues("many")).containsExactly("<", "&");
		assertThat(wrapped.getParameterMap().get("many")).containsExactly("&lt;", "&amp;");
	}

	@Test
	@DisplayName("查询参数被 HTML 转义，& 不会二次转义")
	void shouldEscapeQueryParameters() throws Exception {
		LxWebProperties.Xss properties = new LxWebProperties.Xss();
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/demo");
		request.setParameter("q", "<script>alert('x')</script>&name=1");

		AtomicReference<String> seen = new AtomicReference<>();
		new XssFilter(properties).doFilter(request, new MockHttpServletResponse(), captureInto(seen));

		assertThat(seen.get()).isEqualTo("&lt;script&gt;alert(&#x27;x&#x27;)&lt;/script&gt;&amp;name=1");
	}

	@Test
	@DisplayName("ignore-urls 命中的路径原样放行")
	void shouldSkipIgnoredUrls() throws Exception {
		LxWebProperties.Xss properties = new LxWebProperties.Xss();
		properties.setIgnoreUrls(List.of("/actuator/**"));
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
		request.setParameter("q", "<b>");

		AtomicReference<String> seen = new AtomicReference<>();
		new XssFilter(properties).doFilter(request, new MockHttpServletResponse(), captureInto(seen));

		assertThat(seen.get()).isEqualTo("<b>");
	}

	@Test
	@DisplayName("过滤器顺序固定为 -200（traceId 之后、Security 之前）")
	void shouldKeepDesignOrder() {
		assertThat(new XssFilter(new LxWebProperties.Xss()).getOrder()).isEqualTo(-200);
		assertThat(new TraceIdFilter(new LxWebProperties.Trace()).getOrder()).isEqualTo(-300);
	}

	private MockFilterChain captureInto(AtomicReference<String> holder) {
		MockFilterChain chain = new MockFilterChain() {
			@Override
			public void doFilter(jakarta.servlet.ServletRequest request, jakarta.servlet.ServletResponse response) {
				holder.set(((jakarta.servlet.http.HttpServletRequest) request).getParameter("q"));
			}
		};
		return chain;
	}
}
