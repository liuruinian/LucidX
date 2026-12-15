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
 * 全局 OpenAPI 路由数据对象（{@code apisix_openapi_routes}）。
 */
@Data
@TableName(value = "apisix_openapi_routes", autoResultMap = true)
public class OpenApiRouteDO {

    @TableId(type = IdType.INPUT)
    private Long id;

    private String routeKey;

    private String routeName;

    private String module;

    private String httpMethod;

    private String uri;

    @TableField(typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String hosts;

    @TableField(typeHandler = JsonbTypeHandler.class, jdbcType = JdbcType.OTHER)
    private String upstreamNodes;

    private String hostHeader;

    private Boolean aclEnabled;

    private String status;

    private String remark;

    private String syncStatus;

    private String syncMessage;

    private OffsetDateTime lastSyncAt;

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
