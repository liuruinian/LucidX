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
 * 字典项数据对象（{@code lx_sys_dict_item}）。
 *
 * <p>全局表，无 {@code tenantId}；已加入租户忽略清单。</p>
 */
@Data
@TableName("lx_sys_dict_item")
public class DictItemDO {

    @TableId(type = IdType.INPUT)
    private Long id;

    private String typeCode;

    private String label;

    private String value;

    private Integer sortNo;

    private String status;

    private String remark;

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
