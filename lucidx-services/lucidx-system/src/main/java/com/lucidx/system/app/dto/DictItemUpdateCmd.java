package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import lombok.Data;

/**
 * 修改字典项入参：类型编码不可改。
 */
@Data
public class DictItemUpdateCmd {

	@NotNull(message = "字典项主键不能为空")
	@Positive
	private Long id;

	@Size(max = 96)
	private String expectedRevision;

	@NotBlank(message = "标签不能为空")
	@Size(max = 128, message = "标签不超过 128 字符")
	private String label;

	@NotBlank(message = "值不能为空")
	@Size(max = 128, message = "值不超过 128 字符")
	private String value;

	@Min(value = 0, message = "排序不能小于 0")
	private int sortNo;

	@Pattern(regexp = "(?i)ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
	private String status;

	@Size(max = 255, message = "备注不超过 255 字符")
	private String remark;
}
