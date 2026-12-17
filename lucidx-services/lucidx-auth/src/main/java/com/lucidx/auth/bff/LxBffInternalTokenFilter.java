package com.lucidx.auth.bff;

import com.lucidx.auth.config.LxAuthProperties;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * BFF 内部登录适配端点鉴权：只允许持有共享内部令牌的 BFF 调用。
 */
@Component
public class LxBffInternalTokenFilter extends OncePerRequestFilter {

    private static final String HEADER = "X-Lx-Internal-Token";
    private final String expectedToken;
    private final ObjectMapper objectMapper;

    public LxBffInternalTokenFilter(LxAuthProperties properties, ObjectMapper objectMapper) {
        this.expectedToken = properties.getInternalToken();
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/internal/bff/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String provided = request.getHeader(HEADER);
        if (!isValid(provided)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            objectMapper.writeValue(response.getWriter(), R.fail(ErrorCode.UNAUTHORIZED, "内部认证失败"));
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean isValid(String provided) {
        if (expectedToken == null || expectedToken.isBlank() || provided == null || provided.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                expectedToken.getBytes(StandardCharsets.UTF_8),
                provided.getBytes(StandardCharsets.UTF_8));
    }
}
