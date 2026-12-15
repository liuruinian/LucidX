package com.lucidx.system.infrastructure.dataobject;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * API-Key 查询投影：在 DO 之外补 tenant_id / tenant_code，仅用于读与跨租户对账，不参与写入。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ApiKeyBindRow extends ApiKeyBindDO {

    private Long tenantId;

    private String tenantCode;
}
