package com.lucidx.system.domain.model.value;

/**
 * 跨租户对账/事件同步时使用的密钥引用。
 */
public record ApiKeyBindRef(long id, long tenantId, String tenantCode) {
}
