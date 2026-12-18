package com.lucidx.system.infrastructure.dataobject;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * tenant_id 由租户拦截器赋值，不接受业务实体显式指定。
 */
@Data
@TableName("lx_sys_organization")
public class OrganizationDO {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String organizationCode;
    private String organizationName;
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
