package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * “同步 API 路由”结果。
 */
@Data
public class OpenApiRouteSyncResultVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private int total;

    private int createdCount;

    private int updatedCount;

    private int disabledCount;

    private int deletedCount;

    private int failedCount;

    private boolean cleanup;

    private OffsetDateTime syncedAt;

    private List<RouteSyncErrorVO> errors = new ArrayList<>();
}
