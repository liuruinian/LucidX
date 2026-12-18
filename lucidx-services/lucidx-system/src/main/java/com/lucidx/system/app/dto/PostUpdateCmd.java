package com.lucidx.system.app.dto;

import jakarta.validation.constraints.*;

public record PostUpdateCmd(@NotNull @Positive Long id,
                            @NotBlank @Size(max = 128) String postName,
                            @Min(0) Integer sortNo,
                            @Pattern(regexp = "ACTIVE|DISABLED") String status) {
}
