package com.lucidx.common.audit;

/**
 * 未认证的技术调用明确标为 UNKNOWN，不把租户编码或请求参数猜成操作者。
 */
public record AuditActor(Long tenantId, AuditEvent.Kind kind, String actorId, String actingBy, String traceId) {
    public static AuditActor unknown(Long tenantId) {
        return new AuditActor(tenantId, AuditEvent.Kind.UNKNOWN, null, null, null);
    }
}
