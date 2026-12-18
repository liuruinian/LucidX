package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 重置密码入参。
 *
 * <p>单独一个 Cmd：重置密码会把该用户其余会话踢下线（S3-9 由 auth 处理），
 * 与"改个昵称"的风险等级完全不同。</p>
 */
@Data
public class UserPasswordCmd {

    @NotBlank(message = "新密码不能为空")
    @Size(min = 8, max = 64, message = "密码长度 8~64")
    @lombok.ToString.Exclude
    private String password;
}
