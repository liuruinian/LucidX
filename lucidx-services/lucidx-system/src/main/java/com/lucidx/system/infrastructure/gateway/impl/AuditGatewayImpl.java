package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.AuditGateway;
import com.lucidx.system.domain.model.entity.AuditRecord;
import com.lucidx.system.domain.model.entity.AuditSearch;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 审计专用 JDBC 适配，所有浏览器查询显式校验租户；不为审计历史建立业务外键。
 */
@Component
public class AuditGatewayImpl implements AuditGateway {
    private final JdbcTemplate jdbc;

    public AuditGatewayImpl(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void appendOutbox(AuditEvent event) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "审计 outbox 必须与业务同事务");
        }
        if (event.source() != AuditEvent.Source.SYSTEM) throw new ServiceException(ErrorCode.FORBIDDEN, "本地 outbox 不接受外部来源");
        jdbc.update("insert into lx_sys_audit_outbox(event_id,tenant_id,event_json,occurred_at) values(?,?,cast(? as jsonb),?)",
            UUID.fromString(event.eventId()), event.tenantId(), AuditJson.encode(event), Timestamp.from(event.occurredAt()));
    }

    @Override
    @Transactional
    public int collect(int limit) {
        if (limit < 1 || limit > 200) throw new IllegalArgumentException("审计批次无效");
        List<String> events = jdbc.queryForList("select event_json::text from lx_sys_audit_outbox "
            + "order by created_at,event_id limit ? for update skip locked", String.class, limit);
        for (String json : events) {
            AuditEvent event = AuditJson.decode(json);
            aggregate(event);
            jdbc.update("delete from lx_sys_audit_outbox where event_id=?", UUID.fromString(event.eventId()));
        }
        return events.size();
    }

    @Override
    @Transactional
    public boolean aggregate(AuditEvent event) {
        UUID id = UUID.fromString(event.eventId());
        String digest = AuditJson.digest(event);
        int inserted = jdbc.update("insert into lx_sys_audit_receipt(event_id,tenant_id,source,digest) values(?,?,?,?) "
            + "on conflict(event_id) do nothing", id, event.tenantId(), event.source().name(), digest);
        if (inserted == 0) {
            String existing = jdbc.queryForObject("select digest from lx_sys_audit_receipt where event_id=?", String.class, id);
            if (!digest.equals(existing)) throw new ServiceException(ErrorCode.CONFLICT, "审计事件 ID 内容冲突，未覆盖原记录");
            return false;
        }
        jdbc.update("insert into lx_sys_audit_event(event_id,tenant_id,source,operation,outcome,event_json,occurred_at) "
                + "values(?,?,?,?,?,cast(? as jsonb),?)", id, event.tenantId(), event.source().name(), event.operation(),
            event.outcome().name(), AuditJson.encode(event), Timestamp.from(event.occurredAt()));
        return true;
    }

    @Override
    public PageResult<AuditRecord> page(AuditSearch search) {
        var args = new ArrayList<Object>();
        var where = new StringBuilder(" where 1=1");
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
        Long total = jdbc.queryForObject("select count(*) from lx_sys_audit_event" + where, Long.class, args.toArray());
        args.add(search.pageSize());
        args.add((long) (search.pageNum() - 1) * search.pageSize());
        List<AuditRecord> rows = jdbc.query("select event_json::text,received_at from lx_sys_audit_event" + where
            + " order by occurred_at desc,event_id limit ? offset ?", (rs, row) -> new AuditRecord(
            AuditJson.decode(rs.getString(1)), rs.getTimestamp(2).toInstant()), args.toArray());
        return PageResult.of(rows, total == null ? 0 : total, search.pageNum(), search.pageSize());
    }

    @Override
    public Optional<AuditRecord> find(String eventId) {
        UUID id;
        try {
            id = UUID.fromString(eventId);
        } catch (RuntimeException error) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "审计事件 ID 无效");
        }
        var args = new ArrayList<Object>();
        args.add(id);
        var where = new StringBuilder(" where event_id=?");
        scope(where, args, null);
        var rows = jdbc.query("select event_json::text,received_at from lx_sys_audit_event" + where,
            (rs, row) -> new AuditRecord(AuditJson.decode(rs.getString(1)), rs.getTimestamp(2).toInstant()), args.toArray());
        return rows.stream().findFirst();
    }

    @Override
    @Transactional
    public int purgeBefore(Instant cutoff) {
        return jdbc.update("delete from lx_sys_audit_event where received_at<?", Timestamp.from(cutoff));
    }

    private void scope(StringBuilder sql, List<Object> args, Long requested) {
        var tenant = TenantContextHolder.require();
        if (tenant.platformWide()) {
            if (requested != null) {
                sql.append(" and tenant_id=?");
                args.add(requested);
            }
        } else {
            if (requested != null && !requested.equals(tenant.tenantId()))
                throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED, "审计查询不能越过当前租户");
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
