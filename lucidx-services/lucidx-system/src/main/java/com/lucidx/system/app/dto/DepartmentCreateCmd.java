package com.lucidx.system.app.dto;

import jakarta.validation.constraints.*;

public record DepartmentCreateCmd(@NotNull @Positive Long organizationId,
                                  @PositiveOrZero Long parentId,
                                  @NotBlank @Size(max = 64) String departmentCode,
                                  @NotBlank @Size(max = 128) String departmentName,
                                  @Min(0) Integer sortNo) {
}
