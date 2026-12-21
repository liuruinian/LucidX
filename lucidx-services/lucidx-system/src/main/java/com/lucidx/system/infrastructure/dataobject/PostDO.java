package com.lucidx.system.infrastructure.dataobject;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 岗位数据对象，不包含角色绑定。
 */
@Data
@TableName("lx_sys_post")
public class PostDO {
	@TableId(type = IdType.INPUT)
	private Long id;
	private Long organizationId;
	private String postCode;
	private String postName;
	private Integer sortNo;
	private String status;
	@TableField(fill = FieldFill.INSERT)
	private String createdBy;
	@TableField(fill = FieldFill.INSERT)
	private OffsetDateTime createdAt;
	@TableField(fill = FieldFill.INSERT_UPDATE)
	private String updatedBy;
	@TableField(fill = FieldFill.INSERT_UPDATE)
	private OffsetDateTime updatedAt;
}
