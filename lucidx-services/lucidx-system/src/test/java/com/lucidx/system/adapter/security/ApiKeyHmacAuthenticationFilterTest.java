package com.lucidx.system.adapter.security;

import jakarta.servlet.FilterChain;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.security.handler.LxJsonAuthenticationEntryPoint;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.DeveloperPortalService;
import com.lucidx.system.app.service.support.DeveloperPrincipal;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApiKeyHmacAuthenticationFilterTest {

	private final DeveloperPortalService service = mock(DeveloperPortalService.class);

	private final LxJsonAuthenticationEntryPoint entryPoint = mock(LxJsonAuthenticationEntryPoint.class);

	private final ApiKeyHmacAuthenticationFilter filter = new ApiKeyHmacAuthenticationFilter(this.service,
		this.entryPoint);

	@Test
	void validHmacShouldEstablishAuthenticationAndTenantContext() throws Exception {
		MockHttpServletRequest request = request("Signature keyId=\"ak_demo\",algorithm=\"hmac-sha256\","
			+ "headers=\"@request-target date\",signature=\"c2ln\"");
		MockHttpServletResponse response = new MockHttpServletResponse();
		DeveloperPrincipal principal = new DeveloperPrincipal(1L,
			LxTenant.of(9L, "tenant-a", IsolationMode.ROW, 0L), "ak_demo", 10L, "alice", "Alice");
		when(this.service.authenticate(eq("ak_demo"), eq("GET"), eq("/openapi/developer/profile"),
			eq("Thu, 24 Dec 2026 00:00:00 GMT"), any())).thenReturn(principal);
		boolean[] continued = new boolean[1];
		FilterChain chain = (ignoredRequest, ignoredResponse) -> {
			continued[0] = true;
			assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
			assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal())
				.isSameAs(principal);
			assertThat(TenantContextHolder.require().tenantId()).isEqualTo(9L);
		};

		this.filter.doFilter(request, response, chain);

		assertThat(continued[0]).isTrue();
		assertThat(response.getStatus()).isEqualTo(200);
		assertThat(TenantContextHolder.getOrNull()).isNull();
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
	}

	@Test
	void bffBearerTokenShouldNotReachController() throws Exception {
		MockHttpServletRequest request = request("Bearer browser-session-token");
		MockHttpServletResponse response = new MockHttpServletResponse();
		when(this.service.authenticate(any(), any(), any(), any(), any()))
			.thenThrow(new ServiceException(ErrorCode.UNAUTHORIZED, "invalid"));
		FilterChain chain = mock(FilterChain.class);

		this.filter.doFilter(request, response, chain);

		verify(this.entryPoint).commence(eq(request), eq(response), any());
		verify(chain, never()).doFilter(any(), any());
	}

	@Test
	void downstreamRuntimeFailureShouldNotBeConvertedToAuthenticationFailure() throws Exception {
		MockHttpServletRequest request = request("Signature keyId=\"ak_demo\",algorithm=\"hmac-sha256\","
			+ "headers=\"@request-target date\",signature=\"c2ln\"");
		MockHttpServletResponse response = new MockHttpServletResponse();
		DeveloperPrincipal principal = new DeveloperPrincipal(1L,
			LxTenant.of(9L, "tenant-a", IsolationMode.ROW, 0L), "ak_demo", 10L, "alice", "Alice");
		when(this.service.authenticate(eq("ak_demo"), eq("GET"), eq("/openapi/developer/profile"),
			eq("Thu, 24 Dec 2026 00:00:00 GMT"), any())).thenReturn(principal);
		IllegalStateException downstream = new IllegalStateException("downstream failed");
		FilterChain chain = (ignoredRequest, ignoredResponse) -> {
			throw downstream;
		};

		assertThatThrownBy(() -> this.filter.doFilter(request, response, chain))
			.isSameAs(downstream);
		assertThat(response.getStatus()).isEqualTo(200);
		verify(this.entryPoint, never()).commence(any(), any(), any());
	}

	@Test
	void browserDateHeaderShouldAuthenticateWhenStandardDateIsAbsent() throws Exception {
		MockHttpServletRequest request = request("Signature keyId=\"ak_demo\",algorithm=\"hmac-sha256\","
			+ "headers=\"@request-target date\",signature=\"c2ln\"");
		request.removeHeader("Date");
		request.addHeader("X-Lx-Date", "Thu, 24 Dec 2026 00:00:00 GMT");
		DeveloperPrincipal principal = new DeveloperPrincipal(1L,
			LxTenant.of(9L, "tenant-a", IsolationMode.ROW, 0L), "ak_demo", 10L, "alice", "Alice");
		when(this.service.authenticate(eq("ak_demo"), eq("GET"), eq("/openapi/developer/profile"),
			eq("Thu, 24 Dec 2026 00:00:00 GMT"), any())).thenReturn(principal);

		this.filter.doFilter(request, new MockHttpServletResponse(), mock(FilterChain.class));

		verify(this.service).authenticate(eq("ak_demo"), eq("GET"), eq("/openapi/developer/profile"),
			eq("Thu, 24 Dec 2026 00:00:00 GMT"), any());
	}

	@Test
	void conflictingDateHeadersShouldFailClosed() throws Exception {
		MockHttpServletRequest request = request("Signature keyId=\"ak_demo\",algorithm=\"hmac-sha256\","
			+ "headers=\"@request-target date\",signature=\"c2ln\"");
		request.addHeader("X-Lx-Date", "Fri, 25 Dec 2026 00:00:00 GMT");
		FilterChain chain = mock(FilterChain.class);

		this.filter.doFilter(request, new MockHttpServletResponse(), chain);

		verify(chain, never()).doFilter(any(), any());
		verify(this.entryPoint).commence(any(), any(), any());
	}

	private static MockHttpServletRequest request(String authorization) {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/openapi/developer/profile");
		request.addHeader("Date", "Thu, 24 Dec 2026 00:00:00 GMT");
		request.addHeader("Authorization", authorization);
		return request;
	}
}
