package com.lucidx.auth.config;

import com.lucidx.common.core.constant.LxConstants;
import feign.RequestInterceptor;
import feign.RequestTemplate;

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
        if (token != null && !token.isBlank()) {
            template.header(LxConstants.HEADER_INTERNAL_TOKEN, token);
        }
    }
}
