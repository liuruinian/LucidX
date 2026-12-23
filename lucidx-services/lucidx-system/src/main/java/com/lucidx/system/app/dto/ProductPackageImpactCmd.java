package com.lucidx.system.app.dto;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import lombok.Data;
import org.jspecify.annotations.Nullable;

/**
 * 产品包变更影响预览入参（不落库）。
 */
@Data
public class ProductPackageImpactCmd {

	/**
	 * 编辑已有产品包时传入；新建预览可为空
	 */
	@Positive
	private @Nullable Long packageId;

	@Size(max = 96)
	private @Nullable String expectedRevision;

	@NotEmpty(message = "请至少选择一个资源")
	@Size(max = 2000, message = "产品包资源不能超过 2000 项")
	private List<@NotNull @Positive Long> resourceIds;
}
