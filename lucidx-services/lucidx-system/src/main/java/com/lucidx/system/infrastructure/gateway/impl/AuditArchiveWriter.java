package com.lucidx.system.infrastructure.gateway.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;

import org.springframework.jdbc.core.JdbcTemplate;

/** 在同一事务内按链追加审计归档；咨询锁避免并发批次产生重复序列。 */
final class AuditArchiveWriter {

	private static final String GENESIS_HASH = "0".repeat(64);

	private final JdbcTemplate jdbc;

	AuditArchiveWriter(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	int append(Collection<AuditEvent> events) {
		Map<String, List<AuditEvent>> grouped = new TreeMap<>();
		for (AuditEvent event : events) {
			if (event != null && !"NONE".equals(event.metadata().get("archivePolicy"))) {
				grouped.computeIfAbsent(chainId(event.tenantId()), ignored -> new ArrayList<>()).add(event);
			}
		}
		int appended = 0;
		for (Map.Entry<String, List<AuditEvent>> entry : grouped.entrySet()) {
			appended += appendChain(entry.getKey(), entry.getValue());
		}
		return appended;
	}

	private int appendChain(String chainId, List<AuditEvent> events) {
		this.jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", chainId);
		Head head = head(chainId);
		long sequence = head.sequence();
		String previousHash = head.previousHash();
		events.sort(Comparator.comparing(AuditEvent::occurredAt).thenComparing(AuditEvent::eventId));
		int appended = 0;
		for (AuditEvent event : events) {
			String eventJson = AuditJson.encode(event);
			sequence++;
			String entryHash = AuditJson.hash(previousHash + "\n" + sequence + "\n" + eventJson);
			this.jdbc.update("""
				insert into lx_sys_audit_archive_entry
					(chain_id, sequence, event_id, tenant_id, previous_hash, entry_hash, event_json)
				values (?, ?, ?, ?, ?, ?, ?)
				""", chainId, sequence, UUID.fromString(event.eventId()), event.tenantId(), previousHash,
				entryHash, eventJson);
			previousHash = entryHash;
			appended++;
		}
		return appended;
	}

	private Head head(String chainId) {
		List<Head> rows = this.jdbc.query("""
			select sequence, entry_hash from lx_sys_audit_archive_entry
			where chain_id = ? order by sequence desc limit 1
			""", (row, rowNum) -> new Head(row.getLong(1), row.getString(2)), chainId);
		return rows.isEmpty() ? new Head(0, GENESIS_HASH) : rows.getFirst();
	}

	static String chainId(Long tenantId) {
		return tenantId == null ? "global" : "tenant:" + tenantId;
	}

	private record Head(long sequence, String previousHash) {
	}
}
