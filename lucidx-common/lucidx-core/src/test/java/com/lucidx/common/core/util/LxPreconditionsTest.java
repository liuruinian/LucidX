package com.lucidx.common.core.util;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("前置条件校验")
class LxPreconditionsTest {

    @Test
    @DisplayName("条件成立时不抛异常")
    void shouldPassWhenConditionHolds() {
        assertThatCode(() -> LxPreconditions.isTrue(true, ErrorCode.PARAM_INVALID, "不应抛出"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("条件不成立时抛出对应错误码的业务异常")
    void shouldThrowWithExpectedCode() {
        assertThatThrownBy(() -> LxPreconditions.isTrue(false, ErrorCode.PARAM_INVALID, "租户编码不能为空"))
                .isInstanceOf(ServiceException.class)
                .hasMessage("租户编码不能为空")
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.PARAM_INVALID.getCode());
    }

    @Test
    @DisplayName("非空校验：空串同样视为不合法")
    void shouldRejectBlankString() {
        assertThatThrownBy(() -> LxPreconditions.requireNonBlank("  ", ErrorCode.PARAM_INVALID, "用户名不能为空"))
                .isInstanceOf(ServiceException.class);
    }

    @Test
    @DisplayName("非空校验：合法值原样返回")
    void shouldReturnValueWhenPresent() {
        assertThat(LxPreconditions.requireNonNull("x", ErrorCode.PARAM_INVALID, "不能为空")).isEqualTo("x");
    }
}
