// lucidx-codegen:v1 system:asset
package com.lucidx.system.app.dto;

import java.util.HashSet;
import java.util.Set;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.Setter;

/**
 * 资产保存入参。
 *
 * <p>仅接受清单定义的字段；敏感字段通过 setter 记录提交语义，未知字段会被拒绝。</p>
 */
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
		this.provided.add("system:asset:field:email");
		this.email = email;
	}

	/**
	 * 返回本次请求实际提交的敏感字段权限标识。
	 */
	public Set<String> submitted() {
		return Set.copyOf(this.provided);
	}

	/**
	 * 拒绝未知字段，避免调用方拼写错误被静默忽略。
	 */
	@JsonAnySetter
	public void rejectUnknown(String key, Object value) {
		throw new IllegalArgumentException("不支持的资产请求字段");
	}
}
