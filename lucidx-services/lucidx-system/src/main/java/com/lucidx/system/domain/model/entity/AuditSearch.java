package com.lucidx.system.domain.model.entity;

import java.time.Instant;

public record AuditSearch(Long tenantId, String operation, String source, String outcome,
                          Instant from, Instant to, int pageNum, int pageSize) {
    public AuditSearch {
        if (tenantId != null && tenantId <= 0) throw new IllegalArgumentException("审计租户无效");
        if (operation != null && !operation.isBlank() && !operation.matches("[a-zA-Z0-9._:-]{1,128}"))
            throw new IllegalArgumentException("审计操作无效");
        if (source != null && !source.isBlank() && !java.util.Set.of("SYSTEM", "AUTH", "BFF").contains(source))
            throw new IllegalArgumentException("审计来源无效");
        if (outcome != null && !outcome.isBlank() && !java.util.Set.of("SUCCESS", "FAILURE").contains(outcome))
            throw new IllegalArgumentException("审计结果无效");
        if (from != null && to != null && from.isAfter(to)) throw new IllegalArgumentException("审计时间范围无效");
        if (pageNum < 1 || pageSize < 1 || pageSize > 200) throw new IllegalArgumentException("审计分页无效");
    }
}
