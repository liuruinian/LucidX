package com.lucidx.common.notify;
/**
 * 在发起业务事务中登记投递。重复请求须使用相同的租户、投递 ID 和内容。
 */
@FunctionalInterface
public interface NoticePublisher {
    void enqueue(Notice notice);
}
