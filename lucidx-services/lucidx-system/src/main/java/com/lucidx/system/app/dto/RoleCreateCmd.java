package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建角色入参。
 */
@Data
public class RoleCreateCmd {

    @NotBlank(message = "角色编码不能为空")
    @Pattern(regexp = "^[A-Z][A-Z0-9_]{2,63}$",
        message = "角色编码必须是大写字母开头、仅含大写字母/数字/下划线，长度 3~64")
    private String roleCode;

    @NotBlank(message = "角色名称不能为空")
    @Size(max = 64, message = "角色名称不超过 64 字符")
    private String roleName;

    /**
     * ALL / SELF / DEPT / CUSTOM，缺省 SELF
     */
    @Pattern(regexp = "(?i)ALL|SELF|DEPT|DEPT_TREE|CUSTOM", message = "数据范围只能是 ALL / SELF / DEPT / DEPT_TREE / CUSTOM")
    private String dataScope;

    @Size(max = 100, message = "自定义组织最多 100 项")
    private java.util.List<Long> scopeOrganizationIds;

    @Size(max = 100, message = "自定义部门最多 100 项")
    private java.util.List<Long> scopeDepartmentIds;
}
