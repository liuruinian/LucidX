package com.lucidx.system.app.dto;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.Instant;

@Data
@EqualsAndHashCode(callSuper = true)
public class AuditPageQuery extends PageQuery {
    private Long tenantId;
    private String operation;
    private String source;
    private String outcome;
    private Instant from;
    private Instant to;

    private String cursor;
}
