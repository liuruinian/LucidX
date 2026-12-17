package com.lucidx.bff.web;

import com.lucidx.bff.auth.BffException;
import com.lucidx.bff.config.LxBffProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BFF 错误响应")
class BffErrorHandlerTest {

    @Test
    void shouldExposeRetryAfterAndSessionExpiredHeaders() {
        BffErrorHandler handler = new BffErrorHandler(new LxBffProperties());
        ResponseEntity<?> rateLimited = handler.handleBffException(new BffException(
                HttpStatus.TOO_MANY_REQUESTS, 429, "尝试过于频繁", Duration.ofSeconds(17), false));
        assertThat(rateLimited.getHeaders().getFirst("Retry-After")).isEqualTo("17");

        ResponseEntity<?> expired = handler.handleBffException(new BffException(
                HttpStatus.UNAUTHORIZED, 401, "登录状态已失效", null, true));
        assertThat(expired.getHeaders().getFirst("X-Lx-Session-Expired")).isEqualTo("true");
        assertThat(expired.getHeaders().getFirst("Set-Cookie")).contains("Max-Age=0");
    }
}
