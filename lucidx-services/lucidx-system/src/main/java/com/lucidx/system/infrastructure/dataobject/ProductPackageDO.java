package com.lucidx.system.infrastructure.dataobject;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 产品包表数据对象（{@code lx_sys_product_package}）。
 *
 * <p>全局表，不含 {@code tenantId}，已在 {@code lucidx.tenant.ignore-tables} 中。</p>
 */
@Data
@TableName("lx_sys_product_package")
public class ProductPackageDO {

    @TableId(type = IdType.INPUT)
    private Long id;

    private String packageCode;

    private String packageName;

    private String remark;

    @TableField(fill = FieldFill.INSERT)
    private String createdBy;

    @TableField(fill = FieldFill.INSERT)
    private OffsetDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private String updatedBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private OffsetDateTime updatedAt;
}
