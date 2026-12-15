package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 单个 API-Key 重新同步结果。
 */
@Data
public class ApiKeySyncResultVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String appKey;

    private String syncStatus;

    private String syncMessage;

    private OffsetDateTime lastSyncAt;

    private List<String> effectiveRoutes;
}
