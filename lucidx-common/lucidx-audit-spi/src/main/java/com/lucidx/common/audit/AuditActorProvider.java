package com.lucidx.common.audit;

@FunctionalInterface
public interface AuditActorProvider {
    AuditActor currentActor();
}