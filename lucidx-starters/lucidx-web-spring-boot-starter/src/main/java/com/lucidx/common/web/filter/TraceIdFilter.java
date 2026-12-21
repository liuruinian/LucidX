package com.lucidx.common.web.filter;

import java.io.IOException;
import java.util.Enumeration;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.web.property.LxWebProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * traceId 透传：优先沿用上游（网关）传来的头，没有就生成一个。
 *
 * <p>顺序 -300：必须在 Spring Security（-100）与 Logbook（-80）之前，
 * 否则认证失败的请求日志里没有 traceId，线上排查会自动断在第一个错误上。</p>
 *
 * <p>结束时必须清 MDC 与 {@link TraceContext}：线程池复用线程，残留值会串到下一个请求的日志里。</p>
 */
public class TraceIdFilter extends OncePerRequestFilter implements Ordered {
	/**
	 * 与设计 2.2 的过滤器顺序一致
	 */
	public static final int ORDER = -300;

	private static final Logger log = LoggerFactory.getLogger(TraceIdFilter.class);

	private final LxWebProperties.Trace properties;

	public TraceIdFilter(LxWebProperties.Trace properties) {
		this.properties = properties;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
		throws ServletException, IOException {
		String traceId = resolveTraceId(request);
		TraceContext.set(traceId);
		MDC.put(LxConstants.MDC_TRACE_ID, traceId);
		try {
			response.setHeader(this.properties.getHeader(), traceId);
			filterChain.doFilter(request, response);
			// 内层租户过滤器已清空线程变量，只从验签后写入的请求属性回填。
			Object tenant = request.getAttribute(TraceContext.VERIFIED_TENANT_ATTRIBUTE);
			if (tenant instanceof String code && TraceContext.isSafe(code)) {
				MDC.put(LxConstants.MDC_TENANT_CODE, code);
			}
			log.info("HTTP_REQUEST status={}", response.getStatus());
		}
		finally {
			MDC.remove(LxConstants.MDC_TENANT_CODE);
			MDC.remove(LxConstants.MDC_TRACE_ID);
			TraceContext.clear();
		}
	}

	@Override
	public int getOrder() {
		return ORDER;
	}

	private String resolveTraceId(HttpServletRequest request) {
		Enumeration<String> values = request.getHeaders(this.properties.getHeader());
		if (values != null && values.hasMoreElements()) {
			String candidate = values.nextElement();
			if (!values.hasMoreElements() && TraceContext.isSafe(candidate)) {
				return candidate;
			}
		}
		return TraceContext.generate();
	}
}
