package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import org.jspecify.annotations.Nullable;

/**
 * 启停租户入参。
 *
 * <p>单独一个 Cmd 而不是复用 Update：启停会递增 {@code sessionVersion} 把在线用户踢下线，
 * 与"改个名字"是两类操作，混在一个接口里很容易被前端顺手带过去。</p>
 */
@Data
public class TenantStatusCmd {

	/** 由控制器在请求体校验通过后从路径赋值。 */
	@JsonIgnore
	private Long id;

	@Size(max = 96)
	private @Nullable String expectedRevision;

	@NotBlank(message = "目标状态不能为空")
	@Pattern(regexp = "(?i)ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
	private String status;
}
