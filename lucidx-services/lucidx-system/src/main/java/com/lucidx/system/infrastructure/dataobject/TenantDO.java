package com.lucidx.system.infrastructure.dataobject;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 租户表数据对象（{@code lx_sys_tenant}）。
 *
 * <p>不含 {@code tenantId}：租户表本身是全局表，已在 {@code lucidx.tenant.ignore-tables} 中，
 * 反过来给它加 tenant_id 才是错的。</p>
 *
 * <p>{@code delFlag} 用 {@link TableLogic}：查询自动追加 {@code del_flag='0'}，
 * {@code deleteById} 变成 UPDATE。配合库里的部分唯一索引，软删后编码可复用。</p>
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

    @TableField(fill = FieldFill.INSERT)
    private String createdBy;

    @TableField(fill = FieldFill.INSERT)
    private OffsetDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private String updatedBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private OffsetDateTime updatedAt;

    @TableLogic(value = "0", delval = "1")
    private String delFlag;
}
