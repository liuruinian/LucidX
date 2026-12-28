// lucidx-codegen:v1 system:asset
package com.lucidx.system.app.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 资产响应；受保护字段按操作投影，隐藏值不会进入 VO，序列化时由 {@code @JsonInclude} 排除空字段。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AssetVO(
	long id,
	String code,
	String name,
	Integer quantity,
	Boolean enabled,
	String email
) {
	@Override
	public String toString() {
		return "AssetVO[id=" + this.id + "]";
	}
}
