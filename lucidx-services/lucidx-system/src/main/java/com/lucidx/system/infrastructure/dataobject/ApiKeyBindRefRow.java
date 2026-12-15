package com.lucidx.system.infrastructure.dataobject;

import lombok.Data;

/**
 * 对账/事件同步投影。
 */
@Data
public class ApiKeyBindRefRow {

    private Long id;

    private Long tenantId;

    private String tenantCode;
}
