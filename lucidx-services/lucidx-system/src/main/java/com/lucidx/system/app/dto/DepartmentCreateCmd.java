package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record DepartmentCreateCmd(@NotNull @Positive Long organizationId,
									@PositiveOrZero Long parentId,
									@NotBlank @Size(max = 64) String departmentCode,
									@NotBlank @Size(max = 128) String departmentName,
									@Min(0) Integer sortNo) {
}
