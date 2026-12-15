package com.lucidx.system.infrastructure.dataobject;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucidx.system.infrastructure.typehandler.JsonbTypeHandler;
import lombok.Data;
import org.apache.ibatis.type.JdbcType;

import java.time.OffsetDateTime;

/**
 * API-Key 绑定表数据对象（{@code apisix_ak_custom_binds}）。
 *
 * <p><b>刻意不声明 tenantId</b>：租户列由租户拦截器补写与过滤。</p>
 */
@Data
@TableName(value = "apisix_ak_custom_binds", autoResultMap = true)
public class ApiKeyBindDO {

    @TableId(type = IdType.INPUT)
    private Long id;

    private String customerCode;

    private String customerName;

    private String customerType;

    private String contactPerson;

    private String contactPhone;

    private String contactEmail;

    private String region;

    private String appKey;

    private String secretKey;

    private Long userId;

    private Integer bindStatus;

    private OffsetDateTime bindTime;

    private OffsetDateTime unbindTime;

    private String bindBy;

    private Integer status;

    private String syncStatus;

    private String syncMessage;

    private OffsetDateTime lastSyncAt;

    private String remark;

    @TableField(typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String extJson;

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

    private Long version;
}
