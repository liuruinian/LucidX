package com.lucidx.common.web.filter;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;
import com.lucidx.common.web.property.LxWebProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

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

    /**
     * 外部传入的 traceId 只接受这个长度内的值，防止被塞进超长头
     */
    private static final int MAX_TRACE_ID_LENGTH = 64;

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
        response.setHeader(properties.getHeader(), traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            MDC.remove(LxConstants.MDC_TRACE_ID);
            TraceContext.clear();
        }
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    private String resolveTraceId(HttpServletRequest request) {
        String incoming = request.getHeader(properties.getHeader());
        if (incoming != null && !incoming.isBlank() && incoming.length() <= MAX_TRACE_ID_LENGTH) {
            return incoming;
        }
        return UUID.randomUUID().toString().replace("-", "");
    }
}
