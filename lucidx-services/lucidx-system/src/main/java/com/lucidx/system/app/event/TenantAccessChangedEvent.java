package com.lucidx.system.app.event;

/**
 * 租户状态/有效期/删除变化事件：提交后用于刷新该租户下 API-Key 消费者标签。
 */
public record TenantAccessChangedEvent(long tenantId) {
}
