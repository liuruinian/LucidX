package com.lucidx.system.app.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import lombok.Data;

/**
 * 新建产品包，保存经校验的显式资源选择。
 */
@Data
public class ProductPackageCreateCmd {

	@NotBlank(message = "产品包编码不能为空")
	@Pattern(regexp = "^[a-z][a-z0-9_-]{1,63}$",
		message = "产品包编码必须是小写字母开头、仅含小写字母/数字/下划线/中划线，长度 2~64")
	private String packageCode;

	@NotBlank(message = "产品包名称不能为空")
	@Size(max = 128, message = "产品包名称不超过 128 字符")
	private String packageName;

	@Size(max = 500, message = "产品包备注不超过 500 字符")
	private String remark;

	@NotEmpty(message = "请至少选择一个资源")
	@Size(max = 2000, message = "产品包资源不能超过 2000 项")
	private List<@NotNull @Positive Long> resourceIds;
}
