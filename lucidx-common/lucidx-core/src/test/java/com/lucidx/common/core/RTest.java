package com.lucidx.common.core;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("统一响应体 R")
class RTest {

    @Test
    @DisplayName("成功响应：code=0 且 isSuccess 为真")
    void okShouldCarryDataWithSuccessCode() {
        R<String> r = R.ok("payload");

        assertThat(r.code()).isZero();
        assertThat(r.data()).isEqualTo("payload");
        assertThat(r.msg()).isEqualTo(ErrorCode.SUCCESS.getMessage());
        assertThat(r.isSuccess()).isTrue();
    }

    @Test
    @DisplayName("成功响应：data 为 null 时 msg 不能为 null")
    void okWithoutDataShouldKeepMsgNonNull() {
        R<Object> r = R.ok();

        assertThat(r.data()).isNull();
        assertThat(r.msg()).isNotNull();
        assertThat(r.isSuccess()).isTrue();
    }

    @Test
    @DisplayName("失败响应：携带错误码且 isSuccess 为假")
    void failShouldCarryErrorCode() {
        R<Void> r = R.fail(ErrorCode.FORBIDDEN);

        assertThat(r.code()).isEqualTo(403);
        assertThat(r.msg()).isEqualTo(ErrorCode.FORBIDDEN.getMessage());
        assertThat(r.isSuccess()).isFalse();
    }

    @Test
    @DisplayName("失败响应：msg 为 null 时归一为空串，避免前端显示 null")
    void failWithNullMsgShouldNormalizeToEmptyString() {
        R<Void> r = R.fail(1001, null);

        assertThat(r.msg()).isEmpty();
    }

    @Test
    @DisplayName("业务异常转响应：错误码与消息原样透传")
    void failFromServiceExceptionShouldKeepCodeAndMessage() {
        R<Void> r = R.fail(new ServiceException(ErrorCode.CONFLICT, "角色编码已存在"));

        assertThat(r.code()).isEqualTo(ErrorCode.CONFLICT.getCode());
        assertThat(r.msg()).isEqualTo("角色编码已存在");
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
}
