package com.lucidx.common.web.jackson;

import java.util.Map;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.permission.FieldPolicyCarrier;
import com.lucidx.common.permission.SensitiveField;
import com.lucidx.common.web.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;

import static org.assertj.core.api.Assertions.assertThat;

class FieldProtectionModuleTest {
	private final JsonMapper mapper = JsonMapper.builder()
		.addModule(new FieldProtectionModule()).build();

	@Test
	void missingPolicyOmitsSensitiveFieldsEvenIfRawValueWasFilled() throws Exception {
		JsonNode json = this.mapper
				.readTree(this.mapper.writeValueAsString(new Sample("private@example.org", "用户", Map.of())));
		assertThat(json.has("email")).isFalse();
		assertThat(json.get("name").asString()).isEqualTo("用户");
	}

	@Test
	void maskAndRawAreExplicitAndIdempotent() throws Exception {
		FieldProtectionModuleTest.Sample masked = new Sample("private@example.org", "用户",
				Map.of("email", new FieldAccess(FieldAccess.Read.MASKED, false)));
		assertThat(this.mapper.writeValueAsString(masked)).contains("p***@***").doesNotContain("private@example.org");
		FieldProtectionModuleTest.Sample raw = new Sample("private@example.org", "用户",
				Map.of("email", new FieldAccess(FieldAccess.Read.RAW, false)));
		assertThat(this.mapper.writeValueAsString(raw)).contains("private@example.org");
		assertThat(this.mapper.writeValueAsString(new Sample("p***@***", "用户", masked.fieldAccess())))
				.contains("p***@***");
	}

	@Test
	void annotatedBeanWithoutCarrierNeverFallsBackToRaw() throws Exception {
		assertThat(this.mapper.writeValueAsString(new WithoutCarrier("private@example.org", "用户")))
				.doesNotContain("private@example.org", "email");
		assertThat(this.mapper.writeValueAsString(new Sample(null, "用户",
				Map.of("email", new FieldAccess(FieldAccess.Read.MASKED, false))))).doesNotContain("\"email\":null");
	}

	@Test
	void errorResponsesNeverEchoRejectedSensitiveValueOrExceptionMessage() {
		GlobalExceptionHandler handler = new GlobalExceptionHandler();
		BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "cmd");
		binding.addError(new FieldError("cmd", "email", "private@example.org", false, null, null,
				"错误值 private@example.org"));
		assertThat(handler.handleBindException(new BindException(binding)).getBody().msg())
				.doesNotContain("private@example.org");
		assertThat(handler.handleServiceException(new ServiceException(ErrorCode.FORBIDDEN,
				"email=private@example.org")).getBody().msg()).doesNotContain("private@example.org");
		assertThat(handler.handleUnexpected(new IllegalArgumentException("private@example.org")).getBody().msg())
				.isEqualTo(ErrorCode.SYSTEM_ERROR.getMessage());
		assertThat(handler.handleAccessDenied(new org.springframework.security.access
				.AccessDeniedException("private@example.org")).getStatusCode().value()).isEqualTo(403);
		assertThat(handler.handleAuthentication(new org.springframework.security.authentication
				.BadCredentialsException("private@example.org")).getBody().msg()).isEqualTo(
				ErrorCode.UNAUTHORIZED.getMessage());
	}

	record Sample(@SensitiveField(value = "email", mask = SensitiveField.Mask.EMAIL) String email,
			String name, Map<String, FieldAccess> fieldAccess) implements FieldPolicyCarrier {
	}

	record WithoutCarrier(@SensitiveField(value = "email", mask = SensitiveField.Mask.EMAIL) String email,
			String name) {
	}

	@Test
	void handleServiceExceptionKeepsDiagnosticDetailsOutOfServerErrors() {
		IllegalStateException cause = new IllegalStateException("private-cause");
		ServiceException failure = new ServiceException(ErrorCode.SYSTEM_ERROR, "private-message", cause);

		assertThat(failure.getCause()).isSameAs(cause);
		assertThat(new GlobalExceptionHandler().handleServiceException(failure).getBody().msg())
			.isEqualTo(ErrorCode.SYSTEM_ERROR.getMessage());
	}
}
