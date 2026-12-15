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
 * 角色表数据对象（{@code lx_sys_role}）。
 *
 * <p>不含 {@code tenantId}：租户列由拦截器补写与过滤。
 * {@code protected} 是 SQL 非保留关键字，这里用 {@link TableField} 显式绑定列名，
 * 免得字段名与列名不一致时静默查空。</p>
 */
@Data
@TableName("lx_sys_role")
public class RoleDO {

    @TableId(type = IdType.INPUT)
    private Long id;

    private String roleCode;

    private String roleName;

    private String dataScope;

    @TableField("protected")
    private Boolean protectedRole;

    private String status;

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
