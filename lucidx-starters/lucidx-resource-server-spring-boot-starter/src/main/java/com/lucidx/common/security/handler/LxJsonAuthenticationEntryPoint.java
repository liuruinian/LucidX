package com.lucidx.common.security.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.context.TraceContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 未认证统一返回 {@link R}（HTTP 401）。
 *
 * <p>为什么不用默认的空 body：前端拦截器按 {@code code == 401} 触发单飞刷新，
 * 没有响应体就只能靠状态码猜，一旦网关或代理改写状态码就彻底失效。</p>
 */
public class LxJsonAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ObjectMapper objectMapper;

    public LxJsonAuthenticationEntryPoint(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(),
                R.fail(ErrorCode.UNAUTHORIZED).withTraceId(TraceContext.get()));
    }
}
