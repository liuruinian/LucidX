package com.lucidx.bff.auth;

import java.io.Serial;
import java.time.Duration;

import org.jspecify.annotations.Nullable;

import org.springframework.http.HttpStatus;

public class BffException extends RuntimeException {

	@Serial
	private static final long serialVersionUID = 1L;

	private final HttpStatus status;

	private final int code;

	private final @Nullable Duration retryAfter;

	private final boolean sessionExpired;

	public BffException(HttpStatus status, int code, String message) {
		this(status, code, message, null, false, null);
	}

	public BffException(HttpStatus status, int code, String message, @Nullable Throwable cause) {
		this(status, code, message, null, false, cause);
	}

	public BffException(HttpStatus status, int code, String message, @Nullable Duration retryAfter,
			boolean sessionExpired) {
		this(status, code, message, retryAfter, sessionExpired, null);
	}

	BffException(HttpStatus status, int code, String message, @Nullable Duration retryAfter,
			boolean sessionExpired, @Nullable Throwable cause) {
		super(message, cause);
		this.status = status;
		this.code = code;
		this.retryAfter = retryAfter;
		this.sessionExpired = sessionExpired;
	}

	public HttpStatus getStatus() {
		return this.status;
	}

	public int getCode() {
		return this.code;
	}

	public @Nullable Duration getRetryAfter() {
		return this.retryAfter;
	}

	public boolean isSessionExpired() {
		return this.sessionExpired;
	}
}
