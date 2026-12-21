package com.lucidx.system.app;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.system.app.service.AuditService;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** DDL 在测试事务中运行，回滚后不影响共享容器内其他迁移用例。 */
@Transactional
class AuditPartitionIntegrationTest extends AbstractPersistenceIntegrationTest {
	private final AuditService service;

	@Autowired
	AuditPartitionIntegrationTest(JdbcTemplate jdbcTemplate, AuditService service) {
		super(jdbcTemplate);
		this.service = service;
	}

	@Test
	void explicitMaintenanceKeepsHistoryAndReceiptsThenRoutesFutureMonths() {
		this.jdbcTemplate.execute("truncate lx_sys_audit_event, lx_sys_audit_receipt");
		AuditEvent event = new AuditEvent(UUID.randomUUID().toString(), AuditEvent.Source.AUTH, 9101L,
			AuditEvent.Kind.UNKNOWN, null, null, "auth:login", "USER", null, AuditEvent.Outcome.SUCCESS,
			Instant.now(), null, Map.of());
		this.service.ingest(AuditEvent.Source.AUTH, List.of(event));
		this.jdbcTemplate.execute("call lx_prepare_audit_partitions(2, 2)");
		assertThat(kind()).isEqualTo("r");

		this.jdbcTemplate.execute("call lx_prepare_audit_partitions(1, 2)");
		this.jdbcTemplate.execute("call lx_prepare_audit_partitions(1, 2)");

		assertThat(kind()).isEqualTo("p");
		assertThat(this.jdbcTemplate.queryForObject("""
			select count(*) from pg_inherits where inhparent = 'lx_sys_audit_event'::regclass
			""", Integer.class)).isEqualTo(3);
		this.service.ingest(AuditEvent.Source.AUTH, List.of(event));
		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_audit_event", Integer.class)).isOne();
		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_audit_receipt", Integer.class))
				.isOne();
		this.jdbcTemplate.update("""
			insert into lx_sys_audit_event(event_id,tenant_id,source,operation,outcome,event_json,occurred_at)
			select gen_random_uuid(),tenant_id,source,operation,outcome,event_json,
				date_trunc('month', now(), 'UTC') + interval '40 days' from lx_sys_audit_event
			""");
		assertThat(this.jdbcTemplate.queryForList("""
			select relname from pg_class where oid in (select tableoid from lx_sys_audit_event)
			""", String.class)).hasSize(2)
			.contains("lx_sys_audit_event_legacy")
			.anyMatch(name -> name.matches("lx_sys_audit_event_20[0-9]{4}"));
	}

	@Test
	void excessiveOrNullMaintenanceRangeIsRejected() {
		assertThatThrownBy(() -> this.jdbcTemplate.execute("call lx_prepare_audit_partitions(null, 13)"))
			.isInstanceOf(DataAccessException.class)
			.hasMessageContaining("audit partition options");
	}

	@Test
	void conversionRefusesToOrphanDependentViews() {
		this.jdbcTemplate.execute("create view lx_it_audit_view as select event_id from lx_sys_audit_event");
		this.jdbcTemplate.execute("""
			insert into lx_sys_audit_event(event_id,tenant_id,source,operation,outcome,event_json,occurred_at)
			values (gen_random_uuid(),9101,'AUTH','auth:login','SUCCESS','{}',now())
			""");

		assertThatThrownBy(() -> this.jdbcTemplate.execute("call lx_prepare_audit_partitions(1, 1)"))
			.isInstanceOf(DataAccessException.class)
			.hasMessageContaining("audit table dependencies");
	}

	private String kind() {
		return this.jdbcTemplate.queryForObject("""
			select relkind::text from pg_class where oid = 'lx_sys_audit_event'::regclass
			""", String.class);
	}
}
