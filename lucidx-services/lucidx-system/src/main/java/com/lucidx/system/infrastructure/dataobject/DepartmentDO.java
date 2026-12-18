package com.lucidx.system.infrastructure.dataobject;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 部门数据对象，租户列由拦截器维护。
 */
@Data
@TableName("lx_sys_department")
public class DepartmentDO {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long organizationId;
    private Long parentId;
    private String departmentCode;
    private String departmentName;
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
