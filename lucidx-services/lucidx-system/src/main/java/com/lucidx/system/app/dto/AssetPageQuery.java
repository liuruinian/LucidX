// lucidx-codegen:v1 system:asset
package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Size;

import com.lucidx.common.dto.PageQuery;
import lombok.Getter;
import lombok.Setter;

/**
 * 资产分页查询参数。
 */
@Getter
@Setter
public class AssetPageQuery extends PageQuery {
	private static final long serialVersionUID = 1L;

	@Size(max = 64)
	private String code;
}
