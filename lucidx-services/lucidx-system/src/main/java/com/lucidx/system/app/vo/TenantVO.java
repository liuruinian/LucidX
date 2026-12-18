package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 租户列表/详情响应。
 *
 * <p>不继承 {@code BaseVO}：领域对象刻意不携带审计字段（谁改的、什么时候改的属于持久化关注点），
 * 为了填基类再加四个字段只是噪音。需要审计信息时给租户表单独加"操作日志"，而不是把它们塞回聚合。</p>
 */
@Data
public class TenantVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String tenantCode;

    private String tenantName;

    /**
     * PLATFORM / ENTERPRISE
     */
    private String tenantType;

    /**
     * ROW / SCHEMA / DATASOURCE
     */
    private String isolationMode;

    private String schemaName;

    private String dsKey;

    /**
     * ACTIVE / DISABLED
     */
    private String status;

    /**
     * 到期时间，null 表示长期有效
     */
    private OffsetDateTime expireAt;

    /**
     * 人数上限，null 表示不限制
     */
    private Integer maxUsers;

    /**
     * 会话版本：每次启停 +1，前端可据此提示"权限变更需重新登录"
     */
    private Long sessionVersion;

    private String contactPerson;

    private String contactPhone;

    private String boundDomain;

    /**
     * 绑定的产品包主键，null 表示未绑定
     */
    private Long packageId;

    /**
     * 绑定的产品包名称（查询时补充）
     */
    private String packageName;
}
