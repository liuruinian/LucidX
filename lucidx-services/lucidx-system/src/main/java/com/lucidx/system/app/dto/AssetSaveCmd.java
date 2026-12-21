// lucidx-codegen:v1 system:asset
package com.lucidx.system.app.dto;

import java.util.HashSet;
import java.util.Set;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

public class AssetSaveCmd {
    @JsonIgnore
    private final Set<String> provided = new HashSet<>();

    @Getter
    @Setter
    @NotBlank
    @Size(max = 64)
    private String code;

    @Getter
    @Setter
    @NotBlank
    @Size(max = 128)
    private String name;

    @Getter
    @Setter
    @NotNull
    private Integer quantity;

    @Getter
    @Setter
    @NotNull
    private Boolean enabled;

    @Getter
    @Email
    @Size(max = 160)
    private String email;

    public void setEmail(String email) {
        provided.add("system:asset:field:email");
        this.email = email;
    }

    public Set<String> submitted() {
        return Set.copyOf(provided);
    }

    @JsonAnySetter
    public void rejectUnknown(String key, Object value) {
        throw new IllegalArgumentException("不支持的资产请求字段");
    }
}
