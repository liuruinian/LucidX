package com.lucidx.system.app.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.ProtectedCsv;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.AuditPageQuery;
import com.lucidx.system.app.vo.AuditVO;
import com.lucidx.system.app.vo.AuditWindowVO;
import com.lucidx.system.domain.gateway.AuditGateway;
import com.lucidx.system.domain.model.entity.AuditRecord;
import com.lucidx.system.domain.model.entity.AuditSearch;
import org.jspecify.annotations.Nullable;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {
	static final int LOCAL_BATCH_SIZE = 50;

	private final AuditGateway gateway;
	private final AuditProperties properties;
	private final Clock clock;

	public AuditService(AuditGateway gateway, AuditProperties properties,
			ObjectProvider<Clock> clocks) {
		this.gateway = gateway;
		this.properties = properties;
		this.clock = clocks.getIfAvailable(Clock::systemUTC);
	}

	@Transactional
	public List<String> ingest(AuditEvent.Source source, List<AuditEvent> events) {
		if (source == AuditEvent.Source.SYSTEM || events == null || events.isEmpty() || events.size() > 50) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "审计汇聚批次或来源无效");
		}
		for (AuditEvent event : events) {
			if (event == null || event.source() != source) {
				throw new ServiceException(ErrorCode.FORBIDDEN, "审计来源不匹配");
			}
			if (event.occurredAt().isAfter(Instant.now(this.clock).plus(5, ChronoUnit.MINUTES))) {
				throw new ServiceException(ErrorCode.PARAM_INVALID, "审计事件时间无效");
			}
		}
		this.gateway.aggregateBatch(events);
		return events.stream()
			.map(AuditEvent::eventId)
			.toList();
	}

	public int collect() {
		return this.gateway.collect(LOCAL_BATCH_SIZE);
	}

	public AuditGateway.Backlog backlog() {
		return this.gateway.backlog();
	}

	public int purgeExpired() {
		Instant cutoff = Instant.now(this.clock).minus(this.properties.getRetentionDays(), ChronoUnit.DAYS);
		int total = 0;
		int deleted;
		do {
			deleted = this.gateway.purgeBefore(cutoff);
			total = Math.addExact(total, deleted);
		} while (deleted == AuditGateway.RETENTION_BATCH);
		return total;
	}

	@Transactional(readOnly = true)
	public PageResult<AuditVO> page(AuditPageQuery query) {
		PageResult<AuditRecord> result = this.gateway.page(
			search(query, query.getPageNum(), query.getPageSize()));
		return PageResult.of(result.records().stream().map(this::view).toList(),
			result.total(), result.pageNum(), result.pageSize());
	}

	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public AuditWindowVO window(AuditPageQuery query) {
		return window(search(query, 1, query.getPageSize()), query.getCursor());
	}

	private AuditWindowVO window(AuditSearch search, @Nullable String cursor) {
		List<AuditRecord> rows = this.gateway.window(search, cursor);
		List<AuditVO> records = rows.stream()
			.limit(search.pageSize())
			.map(this::view)
			.toList();
		String next = rows.size() > search.pageSize() ? records.getLast().eventId() : null;
		return new AuditWindowVO(records, next);
	}

	@Transactional(readOnly = true)
	public AuditVO detail(String id) {
		return this.gateway.find(id)
			.map(this::view)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "审计记录不存在或不属于当前租户"));
	}

	@Transactional(isolation = Isolation.REPEATABLE_READ)
	@com.lucidx.common.audit.Audited(operation = "system:audit:export", targetType = "AUDIT_EXPORT", targetIndex = -1)
	public byte[] export(AuditPageQuery query) {
		List<AuditVO> records = new ArrayList<>();
		AuditSearch search = search(query, 1, 200);
		String cursor = null;
		do {
			AuditWindowVO part = window(search, cursor);
			records.addAll(part.records());
			cursor = part.nextCursor();
			if (records.size() >= 1000 && cursor != null) {
				throw new ServiceException(ErrorCode.OPERATION_REJECTED, "审计导出最多 1000 条，请缩小筛选范围");
			}
		} while (cursor != null);

		List<String> columns = List.of("eventId", "source", "tenantId", "actorKind", "actorId",
			"actingBy", "operation", "targetType", "targetId", "outcome", "occurredAt", "traceId");
		Map<String, String> labels = new LinkedHashMap<>();
		columns.forEach(column -> labels.put(column, column));
		List<Map<String, Object>> rows = records.stream().map(record -> {
			Map<String, Object> row = new LinkedHashMap<>();
			row.put("eventId", record.eventId());
			row.put("source", record.source());
			row.put("tenantId", record.tenantId());
			row.put("actorKind", record.actorKind());
			row.put("actorId", record.actorId());
			row.put("actingBy", record.actingBy());
			row.put("operation", record.operation());
			row.put("targetType", record.targetType());
			row.put("targetId", record.targetId());
			row.put("outcome", record.outcome());
			row.put("occurredAt", record.occurredAt());
			row.put("traceId", record.traceId());
			return row;
		}).toList();
		return ProtectedCsv.encode(columns, labels, rows);
	}

	private AuditSearch search(AuditPageQuery query, int page, int size) {
		try {
			return new AuditSearch(query.getTenantId(), query.getOperation(), query.getSource(),
				query.getOutcome(), query.getFrom(), query.getTo(), page, size);
		}
		catch (IllegalArgumentException error) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "审计筛选条件无效", error);
		}
	}

	private AuditVO view(AuditRecord record) {
		AuditEvent event = record.event();
		return new AuditVO(event.eventId(), event.source(), event.tenantId(), event.actorKind(),
			event.actorId(), event.actingBy(),
			event.operation(), event.targetType(),
			event.targetId(), event.outcome(), event.occurredAt(), record.receivedAt(), event.traceId(),
			event.metadata());
	}
}
