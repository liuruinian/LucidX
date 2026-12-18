package com.lucidx.common.audit;

/**
 * 成功业务与本地持久发送源共享事务；不得降级为空日志或吞掉写入失败。
 */
@FunctionalInterface
public interface AuditEventSink {
    void append(AuditEvent event);
}
