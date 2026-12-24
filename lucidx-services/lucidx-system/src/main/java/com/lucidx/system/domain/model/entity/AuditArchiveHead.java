package com.lucidx.system.domain.model.entity;

/** 审计哈希链当前头部。 */
public record AuditArchiveHead(String chainId, Long tenantId, long sequence) {
}
