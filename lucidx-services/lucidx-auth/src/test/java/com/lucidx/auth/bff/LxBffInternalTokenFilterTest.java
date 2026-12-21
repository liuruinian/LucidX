package com.lucidx.auth.bff;

import com.lucidx.auth.config.LxAuthProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BFF 内部令牌过滤器")
class LxBffInternalTokenFilterTest {

	@Test
	void shouldRejectMissingOrWrongInternalToken() throws Exception {
		LxAuthProperties properties = new LxAuthProperties();
		properties.setInternalToken(java.util.UUID.randomUUID().toString());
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
		properties.setInternalToken(java.util.UUID.randomUUID().toString());
		LxBffInternalTokenFilter filter = new LxBffInternalTokenFilter(properties, new ObjectMapper());
		MockFilterChain chain = new MockFilterChain();

		MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/bff/authorize");
		request.addHeader("X-Lx-Internal-Token", properties.getInternalToken());
		filter.doFilter(request, new MockHttpServletResponse(), chain);
		assertThat(chain.getRequest()).isNotNull();

		MockHttpServletRequest other = new MockHttpServletRequest("GET", "/oauth2/jwks");
		filter.doFilter(other, new MockHttpServletResponse(), new MockFilterChain());
		assertThat(other.getAttribute("oncePerRequestFilter.skip")).isNull();
	}

	@Test
	void filterWhenApplicationUsesContextPathStillRequiresExactlyOneCredential() throws Exception {
		LxAuthProperties properties = new LxAuthProperties();
		String credential = java.util.UUID.randomUUID().toString();
		properties.setInternalToken(credential);
		LxBffInternalTokenFilter filter = new LxBffInternalTokenFilter(properties, new ObjectMapper());
		for (int count : java.util.List.of(0, 1, 2)) {
			MockHttpServletRequest request = new MockHttpServletRequest("POST", "/auth/internal/bff/authorize");
			request.setContextPath("/auth");
			for (int index = 0; index < count; index++) {
				request.addHeader("X-Lx-Internal-Token", credential);
			}
			MockFilterChain chain = new MockFilterChain();
			MockHttpServletResponse response = new MockHttpServletResponse();

			filter.doFilter(request, response, chain);

			assertThat(response.getStatus()).isEqualTo(count == 1 ? 200 : 401);
			assertThat(chain.getRequest() != null).isEqualTo(count == 1);
			assertThat(response.getContentAsString()).doesNotContain(credential);
		}
	}
}
