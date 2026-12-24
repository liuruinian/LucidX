package com.lucidx.system.adapter.security;

import java.io.IOException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.lucidx.common.security.handler.LxJsonAuthenticationEntryPoint;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.DeveloperPortalService;
import com.lucidx.system.app.service.support.DeveloperPrincipal;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** 只接受 API-Key HMAC，不接受 BFF Cookie 或 Bearer Token。 */
public final class ApiKeyHmacAuthenticationFilter extends OncePerRequestFilter {

	private static final Pattern KEY_ID = Pattern.compile("^Signature keyId=\"([^\"]{1,128})\"");

	private final DeveloperPortalService portal;

	private final LxJsonAuthenticationEntryPoint entryPoint;

	public ApiKeyHmacAuthenticationFilter(DeveloperPortalService portal,
			LxJsonAuthenticationEntryPoint entryPoint) {
		this.portal = portal;
		this.entryPoint = entryPoint;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
			FilterChain filterChain) throws ServletException, IOException {
		if (!request.getRequestURI().startsWith("/openapi/developer/")) {
			filterChain.doFilter(request, response);
			return;
		}
		DeveloperPrincipal principal;
		try {
			String authorization = request.getHeader("Authorization");
			Matcher matcher = KEY_ID.matcher(authorization == null ? "" : authorization);
			if (!matcher.find()) {
				throw new BadCredentialsException("API-Key authentication failed");
			}
			String query = request.getQueryString();
			String requestTarget = request.getRequestURI() + (query == null ? "" : "?" + query);
			String standardDate = request.getHeader("Date");
			String browserDate = request.getHeader("X-Lx-Date");
			if (standardDate != null && browserDate != null && !standardDate.equals(browserDate)) {
				throw new BadCredentialsException("API-Key authentication failed");
			}
			String dateHeader = browserDate == null ? standardDate : browserDate;
			principal = this.portal.authenticate(matcher.group(1), request.getMethod(),
				requestTarget, dateHeader, authorization);
		}
		catch (RuntimeException failure) {
			SecurityContextHolder.clearContext();
			TenantContextHolder.clear();
			this.entryPoint.commence(request, response,
				new BadCredentialsException("API-Key authentication failed", failure));
			return;
		}
		finally {
			SecurityContextHolder.clearContext();
		}
		SecurityContextHolder.getContext().setAuthentication(
			new UsernamePasswordAuthenticationToken(principal, null, List.of()));
		TenantContextHolder.set(principal.tenant());
		try {
			filterChain.doFilter(request, response);
		}
		finally {
			SecurityContextHolder.clearContext();
			TenantContextHolder.clear();
		}
	}
}
