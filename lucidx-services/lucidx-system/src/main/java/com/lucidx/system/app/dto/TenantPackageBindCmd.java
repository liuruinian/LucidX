package com.lucidx.system.app.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Positive;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.lucidx.system.app.vo.TenantPackagePreviewVO;
import lombok.Data;
import org.jspecify.annotations.Nullable;

/**
 * 租户产品包绑定/预览入参：{@code packageId = null} 表示清空产品包。
 */
@Data
public class TenantPackageBindCmd {

	@Positive
	private @Nullable Long packageId;

	@JsonIgnore
	private boolean supplied;

	/** 新页面回传最后一次已核对的预览，保留只提交 packageId 的旧调用方。 */
	private @Nullable TenantPackagePreviewVO expectedPreview;

	public void setPackageId(@Nullable Long packageId) {
		this.supplied = true;
		this.packageId = packageId;
	}

	@JsonIgnore
	@AssertTrue(message = "请明确选择或清空产品包")
	public boolean isPackageSpecified() {
		return this.supplied;
	}
}
