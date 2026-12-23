package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import lombok.Data;

/**
 * 重置密码入参。
 *
 * <p>独立于资料修改，仅替换目标账号的登录密码，不递增整个租户的会话版本。</p>
 */
@Data
public class UserPasswordCmd {

	@NotBlank(message = "新密码不能为空")
	@Size(min = 8, max = 64, message = "密码长度 8~64")
	@lombok.ToString.Exclude
	private String password;
}
