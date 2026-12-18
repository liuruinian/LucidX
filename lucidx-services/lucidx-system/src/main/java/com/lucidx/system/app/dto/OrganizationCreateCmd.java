package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record OrganizationCreateCmd(@NotBlank @Size(max = 64) String organizationCode,
                                    @NotBlank @Size(max = 128) String organizationName,
                                    @Min(0) Integer sortNo) {
}
