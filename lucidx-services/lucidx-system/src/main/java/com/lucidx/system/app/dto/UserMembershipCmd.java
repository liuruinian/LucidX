package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 完整替换归属，空列表表示清空；不接收 tenantId 或角色。
 */
public record UserMembershipCmd(@Positive Long primaryDepartmentId,
                                @NotNull @Size(max = 100) List<@NotNull @Positive Long> departmentIds,
                                @NotNull @Size(max = 100) List<@NotNull @Positive Long> postIds) {
}
