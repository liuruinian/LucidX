package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record PostCreateCmd(@NotNull @Positive Long organizationId,
							@NotBlank @Size(max = 64) String postCode,
							@NotBlank @Size(max = 128) String postName,
							@Min(0) Integer sortNo) {
}
