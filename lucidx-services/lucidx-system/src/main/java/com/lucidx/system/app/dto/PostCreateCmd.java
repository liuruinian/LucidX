package com.lucidx.system.app.dto;

import jakarta.validation.constraints.*;

public record PostCreateCmd(@NotNull @Positive Long organizationId,
                            @NotBlank @Size(max = 64) String postCode,
                            @NotBlank @Size(max = 128) String postName,
                            @Min(0) Integer sortNo) {
}
