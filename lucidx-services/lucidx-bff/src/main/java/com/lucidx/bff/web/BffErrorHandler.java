package com.lucidx.bff.web;

import java.util.concurrent.TimeoutException;

import com.lucidx.bff.auth.BffCookies;
import com.lucidx.bff.auth.BffException;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import io.github.resilience4j.bulkhead.BulkheadFullException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.reactive.function.client.WebClientRequestException;

@RestControllerAdvice
public class BffErrorHandler {

	private static final Logger log = LoggerFactory.getLogger(BffErrorHandler.class);

	private final LxBffProperties properties;

	public BffErrorHandler(LxBffProperties properties) {
		this.properties = properties;
	}

	@ExceptionHandler(BffException.class)
	public ResponseEntity<R<Void>> handleBffException(BffException error) {
		ResponseEntity.BodyBuilder builder = ResponseEntity.status(error.getStatus())
			.header("Cache-Control", "no-store");
		if (error.getRetryAfter() != null) {
			builder.header("Retry-After", String.valueOf(error.getRetryAfter().toSeconds()));
		}
		if (error.isSessionExpired()) {
			builder.header("X-Lx-Session-Expired", "true")
				.header(HttpHeaders.SET_COOKIE,
					BffCookies.clearSessionCookie(this.properties).toString());
		}
		return builder.body(R.fail(error.getCode(), error.getMessage()));
	}

	@ExceptionHandler(IllegalArgumentException.class)
	public ResponseEntity<R<Void>> handleBadRequest(IllegalArgumentException error) {
		return ResponseEntity.badRequest()
			.header("Cache-Control", "no-store")
			.body(R.fail(1001, "请求参数错误"));
	}

	@ExceptionHandler({BulkheadFullException.class, CallNotPermittedException.class,
		WebClientRequestException.class, TimeoutException.class})
	public ResponseEntity<R<Void>> upstreamUnavailable(Exception failure) {
		log.warn("BFF_UPSTREAM_UNAVAILABLE errorType={}", failure.getClass().getSimpleName());
		return ResponseEntity.status(503)
			.header("Cache-Control", "no-store")
			.body(R.fail(1005, "下游服务暂不可用，请确认操作结果"));
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<R<Void>> handleUnexpected(Exception error) {
		log.error("BFF_UNEXPECTED_FAILURE errorType={}", error.getClass().getSimpleName());
		return ResponseEntity.status(500)
			.header("Cache-Control", "no-store")
			.body(R.fail(500, "服务暂不可用，请稍后重试"));
	}
}
