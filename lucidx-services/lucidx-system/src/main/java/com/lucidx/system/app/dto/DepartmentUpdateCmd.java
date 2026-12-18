package com.lucidx.system.app.dto;

import jakarta.validation.constraints.*;

public record DepartmentUpdateCmd(@NotNull @Positive Long id,
                                  @PositiveOrZero Long parentId,
                                  @NotBlank @Size(max = 128) String departmentName,
                                  @Min(0) Integer sortNo,
                                  @Pattern(regexp = "ACTIVE|DISABLED") String status) {
}
