package com.lucidx.bff.web;

import com.lucidx.bff.auth.BffCookies;
import com.lucidx.bff.auth.BffException;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class BffErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(BffErrorHandler.class);

    private final LxBffProperties properties;

    public BffErrorHandler(LxBffProperties properties) {
        this.properties = properties;
    }

    @ExceptionHandler(BffException.class)
    public ResponseEntity<R<Void>> handleBffException(BffException error) {
        var builder = ResponseEntity.status(error.getStatus())
                .header("Cache-Control", "no-store");
        if (error.getRetryAfter() != null) {
            builder.header("Retry-After", String.valueOf(error.getRetryAfter().toSeconds()));
        }
        if (error.isSessionExpired()) {
            builder.header("X-Lx-Session-Expired", "true")
                    .header(org.springframework.http.HttpHeaders.SET_COOKIE,
                            BffCookies.clearSessionCookie(properties).toString());
        }
        return builder.body(R.fail(error.getCode(), error.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<R<Void>> handleBadRequest(IllegalArgumentException error) {
        return ResponseEntity.badRequest()
                .header("Cache-Control", "no-store")
                .body(R.fail(1001, error.getMessage() == null ? "请求参数错误" : error.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<R<Void>> handleUnexpected(Exception error) {
        log.error("BFF 未预期异常: type={}", error.getClass().getSimpleName(), error);
        return ResponseEntity.status(500)
                .header("Cache-Control", "no-store")
                .body(R.fail(500, "服务暂不可用，请稍后重试"));
    }
}
