package com.lucidx.auth.config;
import feign.RequestInterceptor;
import feign.RequestTemplate;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.core.context.TraceContext;

/**
 * Feign 请求拦截器：给所有发往 system 内部契约的请求带上共享令牌头。
 *
 * <p>不逐个客户端配置 header 的原因：漏配一个客户端的表现是运行时 401，
 * 而 401 在认证链路里会被包装成 invalid_grant，排查时很难一眼看到是内部令牌没带。</p>
 */
public class LxInternalTokenInterceptor implements RequestInterceptor {
    private final String token;

    public LxInternalTokenInterceptor(String token) {
        this.token = token;
    }

    @Override
    public void apply(RequestTemplate template) {
        template.removeHeader(LxConstants.HEADER_TRACE_ID);
        String trace = TraceContext.get();
        if (TraceContext.isSafe(trace)) {
            template.header(LxConstants.HEADER_TRACE_ID, trace);
        }

        if (token != null && !token.isBlank()) {
            template.header(LxConstants.HEADER_INTERNAL_TOKEN, token);
        }
    }
}
