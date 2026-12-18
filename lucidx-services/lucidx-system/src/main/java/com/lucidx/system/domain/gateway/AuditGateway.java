package com.lucidx.system.domain.gateway;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.AuditRecord;
import com.lucidx.system.domain.model.entity.AuditSearch;

import java.time.Instant;
import java.util.Optional;

public interface AuditGateway {
    void appendOutbox(AuditEvent event);

    int collect(int limit);

    boolean aggregate(AuditEvent event);

    PageResult<AuditRecord> page(AuditSearch search);

    Optional<AuditRecord> find(String eventId);

    int purgeBefore(Instant cutoff);
}
