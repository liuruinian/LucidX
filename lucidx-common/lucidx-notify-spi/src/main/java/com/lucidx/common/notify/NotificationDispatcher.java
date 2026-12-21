package com.lucidx.common.notify;
/**
 * 领取并处理有限数量的到期发件记录。返回已取走的任务数，包含明确失败的任务。
 */
@FunctionalInterface
public interface NotificationDispatcher {
    int dispatch(int limit);
}
