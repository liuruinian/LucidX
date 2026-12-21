package com.lucidx.bff.web;

import com.lucidx.bff.auth.BffAuditLogger;
import com.lucidx.common.audit.redis.ReactiveAuditQueue;
import com.lucidx.common.core.R;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@ExtendWith(OutputCaptureExtension.class)
class BffLogPrivacyTest {
	@Test
	void doesNotLogCallerFieldsOrExceptionsContainingCredentials(CapturedOutput output) {
		BffAuditLogger audit = new BffAuditLogger(mock(ReactiveAuditQueue.class));
		BffErrorHandler handler = new BffErrorHandler(null);
		String unsafe = "sensitive-fragment\nforged";

		audit.record("LOGIN", unsafe, unsafe, null, "127.0.0.1", "agent", "INVALID_CREDENTIALS", unsafe);
		handler.handleUnexpected(new RuntimeException(unsafe));
		ResponseEntity<R<Void>> badRequest = handler.handleBadRequest(new IllegalArgumentException(unsafe));

		assertThat(output.getAll())
			.contains("AUTH_EVENT", "RuntimeException")
			.doesNotContain("sensitive-fragment");
		assertThat(badRequest.getBody().msg()).doesNotContain("sensitive-fragment");
	}
}
