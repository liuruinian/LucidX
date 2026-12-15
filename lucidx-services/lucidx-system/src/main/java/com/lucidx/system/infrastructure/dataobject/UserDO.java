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
 * 用户表数据对象（{@code lx_sys_user}）。
 *
 * <p><b>刻意不声明 {@code tenantId} 字段</b>：租户列由 MyBatis-Plus 租户拦截器在 INSERT 时补写、
 * 在 SELECT 时追加条件。一旦实体里出现该字段，拦截器会把它当成"业务已显式指定"而不再补值，
 * 结果是插入 NULL、查询条件变成 {@code tenant_id = null}，且没有任何报错。</p>
 */
@Data
@TableName("lx_sys_user")
public class UserDO {

    @TableId(type = IdType.INPUT)
    private Long id;

    private String username;

    private String passwordHash;

    private String nickname;

    private String email;

    private String mobile;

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
