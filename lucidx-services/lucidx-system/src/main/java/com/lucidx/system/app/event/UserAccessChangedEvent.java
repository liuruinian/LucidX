package com.lucidx.system.app.event;

/**
 * 用户状态/删除变化事件：提交后用于刷新该用户绑定的 API-Key 消费者标签。
 */
public record UserAccessChangedEvent(long userId) {
}
