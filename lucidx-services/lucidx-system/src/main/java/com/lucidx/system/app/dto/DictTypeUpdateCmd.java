package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import lombok.Data;

/**
 * 修改字典类型入参。
 *
 * <p>编码不可修改；状态为空表示保持不变。</p>
 */
@Data
public class DictTypeUpdateCmd {

	@NotNull(message = "字典类型主键不能为空")
	@Positive
	private Long id;

	@Size(max = 96)
	private String expectedRevision;

	@NotBlank(message = "字典类型名称不能为空")
	@Size(max = 128, message = "字典类型名称不超过 128 字符")
	private String typeName;

	@Size(max = 255, message = "字典类型说明不超过 255 字符")
	private String description;

	@Pattern(regexp = "(?i)ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
	private String status;
}
