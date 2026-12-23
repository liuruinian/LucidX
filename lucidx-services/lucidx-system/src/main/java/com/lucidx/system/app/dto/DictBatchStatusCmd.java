package com.lucidx.system.app.dto;

import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import lombok.Data;

/**
 * 批量启停字典项入参。
 */
@Data
public class DictBatchStatusCmd {

	@NotEmpty(message = "字典项主键不能为空")
	@Size(max = 500, message = "单次最多处理 500 条")
	private List<@NotNull @Positive Long> ids;

	@Pattern(regexp = "[a-z][a-z0-9_]{2,63}")
	private String typeCode;

	@Size(max = 500)
	private Map<@Positive Long, @NotEmpty @Size(max = 96) String> expectedRevisions;

	@NotBlank
	@Pattern(regexp = "(?i)ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
	private String status;
}
