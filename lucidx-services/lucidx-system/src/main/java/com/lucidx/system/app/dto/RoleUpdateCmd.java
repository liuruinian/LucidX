package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改角色入参：编码不可改（会写进 JWT 的 roles claim）。
 */
@Data
public class RoleUpdateCmd {

    @NotNull(message = "角色主键不能为空")
    private Long id;

    @NotBlank(message = "角色名称不能为空")
    @Size(max = 64, message = "角色名称不超过 64 字符")
    private String roleName;

    @Pattern(regexp = "(?i)ALL|SELF|DEPT|CUSTOM", message = "数据范围只能是 ALL / SELF / DEPT / CUSTOM")
    private String dataScope;

    @Pattern(regexp = "(?i)ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
    private String status;
}
