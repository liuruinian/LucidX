package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 启停租户入参。
 *
 * <p>单独一个 Cmd 而不是复用 Update：启停会递增 {@code sessionVersion} 把在线用户踢下线，
 * 与"改个名字"是两类操作，混在一个接口里很容易被前端顺手带过去。</p>
 */
@Data
public class TenantStatusCmd {

    @NotNull(message = "租户主键不能为空")
    private Long id;

    @NotBlank(message = "目标状态不能为空")
    @Pattern(regexp = "(?i)ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
    private String status;
}
