package com.lucidx.system.app.dto;
import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ProvisionTenantCmd(
    @NotBlank @Pattern(regexp = "^[a-z][a-z0-9_-]{1,63}$") String tenantCode,
    @NotBlank @Size(max = 128) String tenantName,
    @NotNull @Positive Long packageId,
    @NotBlank @Size(max = 128) String organizationName,
    @NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9_.@-]{2,63}$") String username,
    @NotBlank @Size(min = 12, max = 64) @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String password
) {
    @AssertTrue(message = "管理员口令不能超过 72 个 UTF-8 字节")
    public boolean isPasswordLengthValid() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    @JsonAnySetter
    public void rejectUnknown(String name, Object value) {
        throw new IllegalArgumentException("开通请求包含不支持的字段");
    }

    @Override
    public String toString() {
        return "ProvisionTenantCmd[packageId=" + packageId + "]";
    }
}
