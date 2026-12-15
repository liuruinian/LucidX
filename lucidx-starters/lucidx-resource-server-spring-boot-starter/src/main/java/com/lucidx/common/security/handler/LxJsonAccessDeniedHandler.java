package com.lucidx.common.security.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.context.TraceContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 已认证但无权限统一返回 {@link R}（HTTP 403）。
 *
 * <p>403 不做页面跳转：前端只 toast 提示，跳登录页会让用户误以为登录已失效。</p>
 */
public class LxJsonAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    public LxJsonAccessDeniedHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getOutputStream(),
                R.fail(ErrorCode.FORBIDDEN).withTraceId(TraceContext.get()));
    }
}
