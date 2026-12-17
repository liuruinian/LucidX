package com.lucidx.bff.auth;

import org.springframework.http.HttpStatus;

import java.time.Duration;

public class BffException extends RuntimeException {

    private final HttpStatus status;
    private final int code;
    private final Duration retryAfter;
    private final boolean sessionExpired;

    public BffException(HttpStatus status, int code, String message) {
        this(status, code, message, null, false);
    }

    public BffException(HttpStatus status, int code, String message, Duration retryAfter, boolean sessionExpired) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryAfter = retryAfter;
        this.sessionExpired = sessionExpired;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public int getCode() {
        return code;
    }

    public Duration getRetryAfter() {
        return retryAfter;
    }

    public boolean isSessionExpired() {
        return sessionExpired;
    }
}
