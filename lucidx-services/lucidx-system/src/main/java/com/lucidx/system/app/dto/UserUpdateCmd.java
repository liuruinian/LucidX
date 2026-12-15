package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改用户资料入参：不含用户名与密码（前者是身份、后者走独立接口）。
 */
@Data
public class UserUpdateCmd {

    @NotNull(message = "用户主键不能为空")
    private Long id;

    @Size(max = 64, message = "昵称不超过 64 字符")
    private String nickname;

    @Email(message = "邮箱格式不正确")
    @Size(max = 128, message = "邮箱不超过 128 字符")
    private String email;

    @Size(max = 32, message = "手机号不超过 32 字符")
    private String mobile;

    @Pattern(regexp = "(?i)ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
    private String status;
}
