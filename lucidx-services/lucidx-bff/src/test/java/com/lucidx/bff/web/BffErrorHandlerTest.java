package com.lucidx.bff.web;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.concurrent.TimeoutException;

import com.lucidx.bff.auth.BffException;
import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.common.core.R;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.method.annotation.ExceptionHandlerMethodResolver;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("BFF 错误响应")
class BffErrorHandlerTest {

	@Test
	void deadlineUsesTheSanitizedUnavailableResponse() {
		ExceptionHandlerMethodResolver resolver = new ExceptionHandlerMethodResolver(
			BffErrorHandler.class);
		Method method = resolver.resolveMethod(new TimeoutException("private route"));

		assertThat(method).isNotNull();
		assertThat(method.getName()).isEqualTo("upstreamUnavailable");
	}

	@Test
	void upstreamRefusalKeepsTheSessionAndDoesNotReflectCredentialsOrSuggestRetryingAPost() {
		BffErrorHandler handler = new BffErrorHandler(new LxBffProperties());

		ResponseEntity<R<Void>> result = handler.upstreamUnavailable(new IllegalStateException("sensitive location"));

		assertThat(result.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
		assertThat(result.getHeaders().getCacheControl()).isEqualTo("no-store");
		assertThat(result.getHeaders().getFirst("Set-Cookie")).isNull();
		assertThat(result.getHeaders().getFirst("Retry-After")).isNull();
		assertThat(result.getBody().msg()).doesNotContain("sensitive");
	}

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
