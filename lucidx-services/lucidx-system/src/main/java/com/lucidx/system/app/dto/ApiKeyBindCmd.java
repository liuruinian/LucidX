package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 绑定同租户用户入参。
 */
@Data
public class ApiKeyBindCmd {

    @NotNull(message = "绑定用户不能为空")
    @Positive(message = "绑定用户 ID 非法")
    private Long userId;
}
