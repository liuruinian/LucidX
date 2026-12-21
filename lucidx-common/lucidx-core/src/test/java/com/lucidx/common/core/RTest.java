package com.lucidx.common.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("统一响应体 R")
class RTest {

	@Test
	@DisplayName("成功响应：code=0 且 isSuccess 为真")
	void okShouldCarryDataWithSuccessCode() {
		R<String> result = R.ok("payload");

		assertThat(result.code()).isZero();
		assertThat(result.data()).isEqualTo("payload");
		assertThat(result.msg()).isEqualTo(ErrorCode.SUCCESS.getMessage());
		assertThat(result.isSuccess()).isTrue();
	}

	@Test
	@DisplayName("成功响应：data 为 null 时 msg 不能为 null")
	void okWithoutDataShouldKeepMsgNonNull() {
		R<Object> result = R.ok();

		assertThat(result.data()).isNull();
		assertThat(result.msg()).isNotNull();
		assertThat(result.isSuccess()).isTrue();
	}

	@Test
	@DisplayName("失败响应：携带错误码且 isSuccess 为假")
	void failShouldCarryErrorCode() {
		R<Void> result = R.fail(ErrorCode.FORBIDDEN);

		assertThat(result.code()).isEqualTo(403);
		assertThat(result.msg()).isEqualTo(ErrorCode.FORBIDDEN.getMessage());
		assertThat(result.isSuccess()).isFalse();
	}

	@Test
	@DisplayName("失败响应：msg 为 null 时归一为空串，避免前端显示 null")
	void failWithNullMsgShouldNormalizeToEmptyString() {
		R<Void> result = R.fail(1001, null);

		assertThat(result.msg()).isEmpty();
	}

	@Test
	@DisplayName("业务异常转响应：错误码与消息原样透传")
	void failFromServiceExceptionShouldKeepCodeAndMessage() {
		R<Void> result = R.fail(new ServiceException(ErrorCode.CONFLICT, "角色编码已存在"));

		assertThat(result.code()).isEqualTo(ErrorCode.CONFLICT.getCode());
		assertThat(result.msg()).isEqualTo("角色编码已存在");
	}

	@Test
	@DisplayName("回填 traceId 后原对象不变（不可变响应）")
	void withTraceIdShouldReturnNewInstance() {
		R<String> origin = R.ok("a");
		R<String> traced = origin.withTraceId("trace-1");

		assertThat(traced.traceId()).isEqualTo("trace-1");
		assertThat(origin.traceId()).isNull();
		assertThat(traced.data()).isEqualTo(origin.data());
	}

	@Test
	void toStringDoesNotExposeResponseDataOrUserSuppliedText() {
		assertThat(R.ok("private-data").withTraceId("unsafe-trace").toString())
			.doesNotContain("private-data", "unsafe-trace");
		assertThat(R.fail(400, "private-message").toString()).contains("400").doesNotContain("private-message");
	}
}
