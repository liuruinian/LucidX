package com.lucidx.system.app.dto;

import java.time.Instant;

import com.lucidx.common.dto.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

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
