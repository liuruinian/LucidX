package com.lucidx.auth.bff;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.lucidx.auth.config.LxAuthProperties;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.security.InternalCredential;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.ObjectMapper;

import org.springframework.http.MediaType;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * BFF 内部登录适配端点鉴权：只允许持有共享内部令牌的 BFF 调用。
 */
@Component
public class LxBffInternalTokenFilter extends OncePerRequestFilter {

	private static final PathPatternRequestMatcher INTERNAL =
		PathPatternRequestMatcher.pathPattern("/internal/bff/**");

	private final @Nullable String expectedToken;
	private final ObjectMapper objectMapper;

	public LxBffInternalTokenFilter(LxAuthProperties properties, ObjectMapper objectMapper) {
		this.expectedToken = properties.getInternalToken();
		this.objectMapper = objectMapper;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return !INTERNAL.matches(request);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
		throws ServletException, IOException {
		if (!InternalCredential.matches(this.expectedToken, request.getHeaders(LxConstants.HEADER_INTERNAL_TOKEN))) {
			response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			response.setCharacterEncoding(StandardCharsets.UTF_8.name());
			this.objectMapper.writeValue(response.getWriter(), R.fail(ErrorCode.UNAUTHORIZED, "内部认证失败"));
			return;
		}
		chain.doFilter(request, response);
	}
}
