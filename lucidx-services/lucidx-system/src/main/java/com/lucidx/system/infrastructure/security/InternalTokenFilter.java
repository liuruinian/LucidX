package com.lucidx.system.infrastructure.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.core.security.InternalCredential;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.ObjectMapper;

import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * {@code /internal/**} 的共享令牌校验。
 *
 * <p>为什么网关剥离 {@code X-Lx-*} 之后还要再校验一次：K8s 里服务端口是可直连的，
 * 「外部进不来」只是网络策略的承诺，不是代码的保证。认证接口返回密码哈希，
 * 这一层必须是代码级兜底。</p>
 *
 * <p>由 {@link InternalCredential} 校验单个凭据，拒绝缺失、重复和合并的请求头。</p>
 */
public class InternalTokenFilter extends OncePerRequestFilter {

	/**
	 * 安全链（-100）之后、租户过滤器（-90）之前
	 */
	public static final int ORDER = -95;

	private static final Logger log = LoggerFactory.getLogger(InternalTokenFilter.class);

	private static final PathPatternRequestMatcher INTERNAL =
		PathPatternRequestMatcher.pathPattern("/internal/**");

	private final InternalApiProperties properties;
	private final ObjectMapper objectMapper;

	public InternalTokenFilter(InternalApiProperties properties, ObjectMapper objectMapper) {
		this.properties = properties;
		this.objectMapper = objectMapper;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
			FilterChain chain) throws ServletException, IOException {
		if (!INTERNAL.matches(request)) {
			chain.doFilter(request, response);
			return;
		}
		if (InternalCredential.matches(this.properties.getToken(),
				request.getHeaders(LxConstants.HEADER_INTERNAL_TOKEN))) {
			chain.doFilter(request, response);
			return;
		}
		log.warn("内部接口鉴权失败，traceId={}", TraceContext.get());
		reject(response);
	}

	private void reject(HttpServletResponse response) throws IOException {
		response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
		response.setContentType("application/json");
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		// 回填 traceId：内部调用失败时运维需要这条链路号去对日志，不能只给一句“凭证无效”
		R<Void> body = R.<Void>fail(ErrorCode.UNAUTHORIZED, "内部接口凭证无效").withTraceId(TraceContext.get());
		this.objectMapper.writeValue(response.getOutputStream(), body);
	}
}
