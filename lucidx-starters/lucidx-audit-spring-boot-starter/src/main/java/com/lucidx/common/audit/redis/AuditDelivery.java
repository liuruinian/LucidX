package com.lucidx.common.audit.redis;

import com.lucidx.common.audit.AuditEvent;
import reactor.core.publisher.Mono;

@FunctionalInterface
public interface AuditDelivery {
    Mono<Void> confirm(AuditEvent event);
}