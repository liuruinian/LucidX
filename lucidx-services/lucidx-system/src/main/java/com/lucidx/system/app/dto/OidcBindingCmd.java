package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员显式绑定企业身份入参：issuer 必须是受控 HTTPS 发行者，subject 是上游稳定不可变标识。
 */
@Data
public class OidcBindingCmd {

    @NotBlank(message = "issuer 不能为空")
    @Size(max = 512, message = "issuer 不能超过 512 个字符")
    private String issuer;

    @NotBlank(message = "subject 不能为空")
    @Size(max = 255, message = "subject 不能超过 255 个字符")
    private String subject;
}
