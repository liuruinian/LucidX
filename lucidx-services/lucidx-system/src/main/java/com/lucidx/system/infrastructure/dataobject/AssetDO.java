// lucidx-codegen:v1 system:asset
package com.lucidx.system.infrastructure.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/**
 * 资产数据对象，仅用于持久化映射。
 */
@Getter
@Setter
@TableName("lx_demo_asset")
public class AssetDO {
	@TableId(type = IdType.INPUT)
	private Long id;

	private String code;

	private String name;

	private Integer quantity;

	private Boolean enabled;

	private String email;
}
