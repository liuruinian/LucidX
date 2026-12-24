package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record DepartmentUpdateCmd(@NotNull @Positive Long id,
									@PositiveOrZero Long parentId,
									@NotBlank @Size(max = 128) String departmentName,
									@Min(0) Integer sortNo,
									@Pattern(regexp = "ACTIVE|DISABLED") String status,
									@Size(max = 96) String expectedRevision) {
	public DepartmentUpdateCmd(Long id, Long parentId, String departmentName, Integer sortNo, String status) {
		this(id, parentId, departmentName, sortNo, status, null);
	}
}
