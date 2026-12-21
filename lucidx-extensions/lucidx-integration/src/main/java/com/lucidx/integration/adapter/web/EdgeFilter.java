package com.lucidx.integration.adapter.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Enumeration;
import java.util.List;
import java.util.Optional;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.config.ProductionSettings;
import com.lucidx.integration.app.IntegrationService;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** 专用只读入口。网关须在 HMAC 和 ACL 成功后覆盖身份与跳间凭据，禁止公网直接访问服务。 */
final class EdgeFilter extends OncePerRequestFilter {
	private static final JsonMapper JSON = JsonMapper.builder().build();

	private final IntegrationService service;

	private final byte[] proof;

	private final boolean requireTls;

	EdgeFilter(IntegrationService service, String token, boolean requireTls) {
		ProductionSettings.secret("集成入口独立令牌", token);
		this.service = service;
		this.proof = token.getBytes(StandardCharsets.UTF_8);
		this.requireTls = requireTls;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
		throws IOException, ServletException {
		response.setHeader("Cache-Control", "no-store");
		String consumer = singleHeader(request, "X-Consumer-Username");
		String supplied = singleHeader(request, "X-Lx-Edge-Token");
		if (!"GET".equals(request.getMethod()) || request.getQueryString() != null
			|| request.getHeader("Cookie") != null || request.getHeader("Authorization") != null
			|| (this.requireTls && !request.isSecure()) || consumer == null
					|| !consumer.matches("[A-Za-z0-9._:@-]{1,128}")
			|| supplied == null || !MessageDigest.isEqual(this.proof, supplied.getBytes(StandardCharsets.UTF_8))) {
			reject(response, 401, ErrorCode.UNAUTHORIZED);
			return;
		}

		Optional<IntegrationService.Identity> identity = this.service.identify(consumer);
		if (identity.isEmpty()) {
			reject(response, 403, ErrorCode.FORBIDDEN);
			return;
		}
		List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("open:integration:status"));
		PreAuthenticatedAuthenticationToken authentication = new PreAuthenticatedAuthenticationToken(identity.get(),
				null, authorities);
		SecurityContext context = SecurityContextHolder.createEmptyContext();
		context.setAuthentication(authentication);
		try {
			SecurityContextHolder.setContext(context);
			chain.doFilter(request, response);
		}
		finally {
			SecurityContextHolder.clearContext();
		}
	}

	private static @Nullable String singleHeader(HttpServletRequest request, String name) {
		Enumeration<String> values = request.getHeaders(name);
		if (!values.hasMoreElements()) {
			return null;
		}
		String only = values.nextElement();
		return values.hasMoreElements() ? null : only;
	}

	private static void reject(HttpServletResponse response, int status, ErrorCode code) throws IOException {
		response.setStatus(status);
		response.setContentType("application/json;charset=UTF-8");
		JSON.writeValue(response.getOutputStream(), R.fail(code, "开放接口未授权"));
	}
}
