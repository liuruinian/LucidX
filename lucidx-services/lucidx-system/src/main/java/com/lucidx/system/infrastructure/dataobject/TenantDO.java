package com.lucidx.system.infrastructure.dataobject;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 租户表数据对象（{@code lx_sys_tenant}）。
 *
 * <p>不含 {@code tenantId}：租户表本身是全局表，已在 {@code lucidx.tenant.ignore-tables} 中，
 * 反过来给它加 tenant_id 才是错的。</p>
 *
 * <p>删除为物理删除：{@code deleteById} 直接 DELETE，租户编码在删除后可由新租户复用。</p>
 */
@Data
@TableName("lx_sys_tenant")
public class TenantDO {

	@TableId(type = IdType.INPUT)
	private Long id;

	private String tenantCode;

	private String tenantName;

	private String tenantType;

	private String isolationMode;

	private String schemaName;

	private String dsKey;

	private String status;

	private OffsetDateTime expireAt;

	private Integer maxUsers;

	private Long sessionVersion;

	@TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
	private String policyRevision;

	private Long packageId;

	private String contactPerson;

	private String contactPhone;

	private String boundDomain;

	@TableField(fill = FieldFill.INSERT)
	private String createdBy;

	@TableField(fill = FieldFill.INSERT)
	private OffsetDateTime createdAt;

	@TableField(fill = FieldFill.INSERT_UPDATE)
	private String updatedBy;

	@TableField(fill = FieldFill.INSERT_UPDATE)
	private OffsetDateTime updatedAt;

}
