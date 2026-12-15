package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * API-Key 列表/详情 VO；永不包含 Secret。
 */
@Data
public class ApiKeyVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private Long tenantId;

    private String tenantCode;

    private String customerCode;

    private String customerName;

    private String customerType;

    private String contactPerson;

    private String contactPhone;

    private String contactEmail;

    private String region;

    private String appKey;

    private Long userId;

    private String bindUsername;

    private String bindNickname;

    private Integer bindStatus;

    private OffsetDateTime bindTime;

    private OffsetDateTime unbindTime;

    private String bindBy;

    private Integer status;

    private String syncStatus;

    private String syncMessage;

    private OffsetDateTime lastSyncAt;

    private String remark;

    private String extJson;

    private long authorizedRouteCount;

    private long version;

    private OffsetDateTime createdAt;

    private OffsetDateTime updatedAt;
}
