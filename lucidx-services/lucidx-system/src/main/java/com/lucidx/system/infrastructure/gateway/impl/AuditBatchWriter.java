package com.lucidx.system.infrastructure.gateway.impl;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

import org.springframework.jdbc.core.JdbcTemplate;

/** 回执与正文使用同一事务，正文只写本次获准登记的事件。过期事件重投时不会再生成正文。 */
final class AuditBatchWriter {
	private final JdbcTemplate jdbc;

	private final AuditArchiveWriter archives;

	AuditBatchWriter(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
		this.archives = new AuditArchiveWriter(jdbc);
	}

	Written write(Collection<AuditEvent> events) {
		if (events.size() > 200) {
			throw new IllegalArgumentException("审计写入批次超限");
		}
		if (events.isEmpty()) {
			return new Written(0, Set.of());
		}

		// 排序消除同一批事件逆序重投时唯一索引上的循环等待。
		SortedMap<UUID, Row> rows = new TreeMap<UUID, Row>();
		for (AuditEvent event : events) {
			UUID id = UUID.fromString(event.eventId());
			String json = AuditJson.encode(event);
			Row row = new Row(id, event, json, AuditJson.hash(json));
			Row previous = rows.putIfAbsent(id, row);
			if (previous != null && !previous.digest().equals(row.digest())) {
				throw conflict();
			}
		}

		Set<UUID> inserted = register(rows.values());
		Set<UUID> conflicts = verifyDuplicates(rows, inserted);
		List<Object[]> bodies = rows.values().stream()
			.filter(row -> inserted.contains(row.id()))
			.map(Row::body)
			.toList();
		if (!bodies.isEmpty()) {
			this.jdbc.batchUpdate("""
				insert into lx_sys_audit_event(event_id,tenant_id,source,operation,outcome,event_json,occurred_at)
				values(?,?,?,?,?,cast(? as jsonb),?)
				""", bodies);
			List<AuditEvent> insertedEvents = rows.values().stream()
				.filter(row -> inserted.contains(row.id()))
				.map(Row::event)
				.toList();
			this.archives.append(insertedEvents);
		}
		return new Written(bodies.size(), conflicts);
	}

	private Set<UUID> register(Collection<Row> rows) {
		String values = String.join(",", Collections.nCopies(rows.size(), "(?,?,?,?)"));
		List<Object> parameters = new ArrayList<Object>();
		for (Row row : rows) {
			parameters.add(row.id());
			parameters.add(row.event().tenantId());
			parameters.add(row.event().source().name());
			parameters.add(row.digest());
		}
		// JDBC 驱动合并 batch 时可能只返回 SUCCESS_NO_INFO。用 RETURNING 准确定位新回执。
		String sql = "insert into lx_sys_audit_receipt(event_id,tenant_id,source,digest) values " + values
			+ " on conflict(event_id) do nothing returning event_id";
		return new HashSet<>(this.jdbc.queryForList(sql, UUID.class, parameters.toArray()));
	}

	private Set<UUID> verifyDuplicates(Map<UUID, Row> rows, Set<UUID> inserted) {
		Set<UUID> duplicates = new HashSet<>(rows.keySet());
		duplicates.removeAll(inserted);
		if (duplicates.isEmpty()) {
			return Set.of();
		}

		String placeholders = String.join(",", Collections.nCopies(duplicates.size(), "?"));
		String sql = "select event_id, digest from lx_sys_audit_receipt where event_id in (" + placeholders + ")";
		Set<UUID> conflicts = new HashSet<>();
		this.jdbc.query(sql, result -> {
			UUID id = result.getObject(1, UUID.class);
			if (!rows.get(id).digest().equals(result.getString(2))) {
				conflicts.add(id);
			}
			duplicates.remove(id);
		}, duplicates.toArray());
		if (!duplicates.isEmpty()) {
			throw new IllegalStateException("重复投递缺少审计回执");
		}
		return Set.copyOf(conflicts);
	}

	static ServiceException conflict() {
		return new ServiceException(ErrorCode.CONFLICT, "审计事件 ID 内容冲突，未覆盖原记录");
	}

	record Written(int inserted, Set<UUID> conflicts) {
	}

	private record Row(UUID id, AuditEvent event, String encoded, String digest) {
		Object[] body() {
			return new Object[]{
				this.id,
				this.event.tenantId(),
				this.event.source().name(),
				this.event.operation(),
				this.event.outcome().name(),
				this.encoded,
				Timestamp.from(this.event.occurredAt())
			};
		}
	}
}
