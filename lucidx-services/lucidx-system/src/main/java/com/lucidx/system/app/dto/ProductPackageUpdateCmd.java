package com.lucidx.system.app.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import com.lucidx.system.app.vo.ProductPackageImpactVO;
import lombok.Data;
import org.jspecify.annotations.Nullable;

/**
 * 编辑产品包入参：编码不可修改，资源闭包会同步到所有已绑定租户。
 */
@Data
public class ProductPackageUpdateCmd {

	@NotNull(message = "产品包主键不能为空")
	@Positive
	private Long id;

	@NotBlank(message = "产品包名称不能为空")
	@Size(max = 128, message = "产品包名称不超过 128 字符")
	private String packageName;

	@Size(max = 500, message = "产品包备注不超过 500 字符")
	private String remark;

	@NotEmpty(message = "请至少选择一个资源")
	@Size(max = 2000, message = "产品包资源不能超过 2000 项")
	private List<@NotNull @Positive Long> resourceIds;

	@Size(max = 96)
	private @Nullable String expectedRevision;

	/** 仅用于比较，实际授权始终由服务端重新计算。 */
	private @Nullable ProductPackageImpactVO expectedImpact;
}
