package com.lucidx.system.infrastructure.gateway.impl;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.AuditGateway;
import com.lucidx.system.domain.model.entity.AuditArchiveEntry;
import com.lucidx.system.domain.model.entity.AuditArchiveHead;
import com.lucidx.system.domain.model.entity.AuditRecord;
import com.lucidx.system.domain.model.entity.AuditSearch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 审计专用 JDBC 适配，所有浏览器查询显式校验租户；不为审计历史建立业务外键。
 */
@Component
public class AuditGatewayImpl implements AuditGateway {
	private static final Logger log = LoggerFactory.getLogger(AuditGatewayImpl.class);

	private final JdbcTemplate jdbc;

	private final AuditBatchWriter batches;

	private final AuditArchiveWriter archives;

	public AuditGatewayImpl(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
		this.batches = new AuditBatchWriter(jdbc);
		this.archives = new AuditArchiveWriter(jdbc);
	}

	@Override
	public void appendOutbox(AuditEvent event) {
		if (!TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "审计 outbox 必须与业务同事务");
		}
		if (event.source() != AuditEvent.Source.SYSTEM) {
			throw new ServiceException(ErrorCode.FORBIDDEN, "本地 outbox 不接受外部来源");
		}
		this.jdbc.update("""
			insert into lx_sys_audit_outbox(event_id,tenant_id,event_json,occurred_at) values(?,?,cast(?\
			\sas jsonb),?)\
			""",
			UUID.fromString(event.eventId()), event.tenantId(), AuditJson.encode(event),
					Timestamp.from(event.occurredAt()));
	}

	@Override
	@Transactional
	public int collect(int limit) {
		if (limit < 1 || limit > 200) {
			throw new IllegalArgumentException("审计批次无效");
		}
		List<Outbox> pending = this.jdbc.query("""
			select event_id, tenant_id, event_json::text from lx_sys_audit_outbox
			where dead_at is null order by created_at, event_id limit ? for update skip locked
			""", (rs, row) -> new Outbox(rs.getObject(1, UUID.class), rs.getObject(2, Long.class),
					rs.getString(3)), limit);
		if (pending.isEmpty()) {
			return 0;
		}

		Map<UUID, AuditEvent> valid = new LinkedHashMap<>();
		Map<UUID, String> dead = new LinkedHashMap<>();
		for (Outbox row : pending) {
			try {
				AuditEvent event = AuditJson.decode(row.json());
				if (event == null || event.source() != AuditEvent.Source.SYSTEM || !row.id().toString()
						.equals(event.eventId())
					|| !Objects.equals(row.tenant(), event.tenantId())) {
					dead.put(row.id(), "INVALID");
					continue;
				}
				valid.put(row.id(), event);
			}
			catch (IllegalArgumentException invalid) {
				dead.put(row.id(), "INVALID");
			}
		}

		AuditBatchWriter.Written written = this.batches.write(valid.values());
		for (UUID id : written.conflicts()) {
			valid.remove(id);
			dead.put(id, "CONFLICT");
		}
		if (!dead.isEmpty()) {
			quarantine(dead);
		}
		if (!valid.isEmpty()) {
			List<Object[]> rows = valid.keySet().stream()
				.map(id -> new Object[]{id})
				.toList();
			this.jdbc.batchUpdate("delete from lx_sys_audit_outbox where event_id = ?", rows);
		}
		return valid.size();
	}

	@Override
	public Backlog backlog() {
		return this.jdbc.queryForObject("""
			select count(*) filter(where dead_at is null), count(*) filter(where dead_at is not null)
			from lx_sys_audit_outbox
			""", (rs, row) -> new Backlog(rs.getLong(1), rs.getLong(2)));
	}

	private void quarantine(Map<UUID, String> dead) {
		List<Object[]> rows = dead.entrySet().stream()
			.map(entry -> new Object[]{entry.getValue(), entry.getKey()})
			.toList();
		this.jdbc.batchUpdate("""
			update lx_sys_audit_outbox set dead_at = now(), failure_code = ? where event_id = ?
			""", rows);
		log.error("AUDIT_DEAD_LETTER source=SYSTEM count={}", dead.size());
	}

	private record Outbox(UUID id, Long tenant, String json) {
	}

	@Override
	@Transactional
	public boolean aggregate(AuditEvent event) {
		return aggregateBatch(List.of(event)) == 1;
	}

	@Override
	@Transactional
	public int aggregateBatch(List<AuditEvent> events) {
		AuditBatchWriter.Written result = this.batches.write(events);
		if (!result.conflicts().isEmpty()) {
			throw AuditBatchWriter.conflict();
		}
		return result.inserted();
	}

	@Override
	public List<AuditRecord> window(AuditSearch search, String cursor) {
		List<Object> args = new ArrayList<Object>();
		StringBuilder where = criteria(search, args);
		if (cursor != null) {
			UUID id = cursorId(cursor);
			// 仅接受本次筛选范围中的锚点，使用数据库实际精度，避免 JSON 纳秒时间戳引起跨页重复。
			List<Object> anchorArgs = new ArrayList<>(args);
			anchorArgs.add(id);
			List<Timestamp> times = this.jdbc.queryForList("select occurred_at from lx_sys_audit_event"
					+ where + " and event_id = ?",
				Timestamp.class, anchorArgs.toArray());
			if (times.size() != 1) {
				throw invalidCursor();
			}
			where.append(" and (occurred_at, event_id) < (?, ?)");
			args.add(times.getFirst());
			args.add(id);
		}
		args.add(search.pageSize() + 1);
		String sql = "select event_json::text, received_at from lx_sys_audit_event" + where
			+ " order by occurred_at desc, event_id desc limit ?";
		return this.jdbc.query(sql, (rs, row) -> new AuditRecord(
			AuditJson.decode(rs.getString(1)), rs.getTimestamp(2).toInstant()), args.toArray());
	}

	private UUID cursorId(String cursor) {
		if (cursor.length() != 36) {
			throw invalidCursor();
		}
		try {
			UUID id = UUID.fromString(cursor);
			if (!id.toString().equalsIgnoreCase(cursor)) {
				throw invalidCursor();
			}
			return id;
		}
		catch (IllegalArgumentException invalid) {
			throw invalidCursor();
		}
	}

	private ServiceException invalidCursor() {
		return new ServiceException(ErrorCode.PARAM_INVALID, "审计游标无效或已过期，请从首页重新查询");
	}

	private StringBuilder criteria(AuditSearch search, List<Object> args) {
		StringBuilder where = new StringBuilder(" where 1=1");
		scope(where, args, search.tenantId());
		filter(where, args, "operation", search.operation());
		filter(where, args, "source", search.source());
		filter(where, args, "outcome", search.outcome());
		if (search.from() != null) {
			where.append(" and occurred_at>=?");
			args.add(Timestamp.from(search.from()));
		}
		if (search.to() != null) {
			where.append(" and occurred_at<=?");
			args.add(Timestamp.from(search.to()));
		}
		return where;
	}

	@Override
	public PageResult<AuditRecord> page(AuditSearch search) {
		List<Object> args = new ArrayList<Object>();
		StringBuilder where = criteria(search, args);
		Long total = this.jdbc.queryForObject("select count(*) from lx_sys_audit_event" + where,
				Long.class, args.toArray());
		args.add(search.pageSize());
		args.add((long) (search.pageNum() - 1) * search.pageSize());
		// 旧客户端仍支持直接跳到指定页，先定位索引再读取该页的正文。
		String sql = "select e.event_json::text, e.received_at from lx_sys_audit_event e join ("
			+ "select event_id, occurred_at from lx_sys_audit_event" + where
			+ " order by occurred_at desc, event_id limit ? offset ?) p using(event_id, occurred_at)"
			+ " order by p.occurred_at desc, p.event_id";
		List<AuditRecord> rows = this.jdbc.query(sql, (rs, row) -> new AuditRecord(
			AuditJson.decode(rs.getString(1)), rs.getTimestamp(2).toInstant()), args.toArray());
		return PageResult.of(rows, total == null ? 0 : total, search.pageNum(), search.pageSize());
	}

	@Override
	public Optional<AuditRecord> find(String eventId) {
		UUID id;
		try {
			id = UUID.fromString(eventId);
		}
		catch (RuntimeException error) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "审计事件 ID 无效", error);
		}
		List<Object> args = new ArrayList<Object>();
		args.add(id);
		StringBuilder where = new StringBuilder(" where event_id=?");
		scope(where, args, null);
		List<AuditRecord> rows = this.jdbc.query("select event_json::text,received_at from lx_sys_audit_event" + where,
			(rs, row) -> new AuditRecord(AuditJson.decode(rs.getString(1)), rs.getTimestamp(2).toInstant()),
					args.toArray());
		return rows.stream().findFirst();
	}

	@Override
	@Transactional
	public int purgeBefore(Instant cutoff) {
		return this.jdbc.update("""
			with expired as (
			\s\sselect event_id, occurred_at from lx_sys_audit_event
			\s\swhere received_at < ? order by received_at, event_id limit ? for update skip locked
			)
			delete from lx_sys_audit_event e using expired x
			where e.event_id = x.event_id and e.occurred_at = x.occurred_at
			""", Timestamp.from(cutoff), RETENTION_BATCH);
	}

	@Override
	@Transactional
	public int archivePending(int limit) {
		if (limit < 1 || limit > 200) {
			throw new IllegalArgumentException("审计归档批次必须为 1 至 200");
		}
		List<String> pending = this.jdbc.query("""
			select e.event_json::text from lx_sys_audit_event e
			where not exists (
				select 1 from lx_sys_audit_archive_entry a where a.event_id = e.event_id
			)
			and coalesce(e.event_json->>'archivePolicy', 'HASH_CHAIN') <> 'NONE'
			order by e.occurred_at, e.event_id limit ? for update of e skip locked
			""", (row, rowNum) -> row.getString(1), limit);
		List<AuditEvent> events = pending.stream().map(AuditJson::decode).toList();
		return this.archives.append(events);
	}

	@Override
	public List<AuditArchiveEntry> archiveWindow(String chainId, long fromSequence, long toSequence) {
		return this.jdbc.query("""
			select chain_id, sequence, event_id, tenant_id, previous_hash, entry_hash, event_json, archived_at
			from lx_sys_audit_archive_entry
			where chain_id = ? and sequence between ? and ?
			order by sequence
			""", (row, rowNum) -> new AuditArchiveEntry(row.getString(1), row.getLong(2),
				row.getObject(3, UUID.class), row.getObject(4, Long.class), row.getString(5), row.getString(6),
				row.getString(7), row.getTimestamp(8).toInstant()), chainId, fromSequence, toSequence);
	}

	@Override
	public Optional<AuditArchiveEntry> archivePoint(String chainId, long sequence) {
		List<AuditArchiveEntry> rows = this.jdbc.query("""
			select chain_id, sequence, event_id, tenant_id, previous_hash, entry_hash, event_json, archived_at
			from lx_sys_audit_archive_entry where chain_id = ? and sequence = ?
			""", (row, rowNum) -> new AuditArchiveEntry(row.getString(1), row.getLong(2),
				row.getObject(3, UUID.class), row.getObject(4, Long.class), row.getString(5), row.getString(6),
				row.getString(7), row.getTimestamp(8).toInstant()), chainId, sequence);
		return rows.stream().findFirst();
	}

	@Override
	public List<AuditArchiveHead> archiveHeads() {
		return this.jdbc.query("""
			select chain_id, max(tenant_id), max(sequence)
			from lx_sys_audit_archive_entry group by chain_id order by chain_id
			""", (row, rowNum) -> new AuditArchiveHead(row.getString(1), row.getObject(2, Long.class),
				row.getLong(3)));
	}

	private void scope(StringBuilder sql, List<Object> args, Long requested) {
		LxTenant tenant = TenantContextHolder.require();
		if (tenant.platformWide()) {
			if (requested != null) {
				sql.append(" and tenant_id=?");
				args.add(requested);
			}
		}
		else {
			if (requested != null && !requested.equals(tenant.tenantId())) {
				throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED, "审计查询不能越过当前租户");
			}
			sql.append(" and tenant_id=?");
			args.add(tenant.tenantId());
		}
	}

	private void filter(StringBuilder sql, List<Object> args, String column, String value) {
		if (value != null && !value.isBlank()) {
			sql.append(" and ").append(column).append("=?");
			args.add(value);
		}
	}
}
