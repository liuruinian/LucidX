package com.lucidx.system.app;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.notify.NoticePublisher;
import com.lucidx.common.notify.NotificationDispatcher;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.ProvisionTenantCmd;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.service.TenantProvisioningService;
import com.lucidx.system.app.vo.ProvisioningVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

@TestPropertySource(properties = {"lucidx.provisioning.enabled=true", "lucidx.notify.enabled=true"})
@MockitoSpyBean(types = NoticePublisher.class)
class TenantProvisioningIntegrationTest extends AbstractPersistenceIntegrationTest {
	private final long operator = IdGenerator.nextId();

	private final long operatorRole = IdGenerator.nextId();

	private final long packageId = IdGenerator.nextId();

	private final UUID request = UUID.randomUUID();

	private final String code = "p" + this.operator;

	private final String password = UUID.randomUUID().toString();

	private final TenantProvisioningService service;

	private final PermissionQueryService permissions;

	private final NotificationDispatcher dispatcher;

	private final PasswordEncoder encoder;

	private final NoticePublisher publisher;

	@Autowired
	TenantProvisioningIntegrationTest(
		JdbcTemplate jdbcTemplate,
		TenantProvisioningService service,
		PermissionQueryService permissions,
		NotificationDispatcher dispatcher,
		PasswordEncoder encoder,
		NoticePublisher publisher
	) {
		super(jdbcTemplate);
		this.service = service;
		this.permissions = permissions;
		this.dispatcher = dispatcher;
		this.encoder = encoder;
		this.publisher = publisher;
	}

	@BeforeEach
	void setup() {
		this.jdbcTemplate.update("""
			insert into lx_sys_user(id, tenant_id, username, password_hash) values (?, 1, ?, 'disabled')
			""", this.operator, this.code);
		this.jdbcTemplate.update("""
			insert into lx_sys_role(id, tenant_id, role_code, role_name, data_scope)
			values (?, 1, ?, '开通操作员', 'ALL')
			""", this.operatorRole, "P" + this.operator);
		this.jdbcTemplate.update("insert into lx_sys_user_role(user_id, role_id) values (?, ?)",
				this.operator, this.operatorRole);
		this.jdbcTemplate.update("""
			insert into lx_sys_role_resource(role_id, resource_id)
			select ?, id from lx_sys_resource where id in (1101, 1104, 3610)
			""", this.operatorRole);
		this.jdbcTemplate.update("""
			insert into lx_sys_product_package(id, package_code, package_name) values (?, ?, '开通测试')
			""", this.packageId, this.code);
		this.jdbcTemplate.update("""
			insert into lx_sys_product_package_resource(package_id, resource_id) values (?, 1200), (?, 3500)
			""", this.packageId, this.packageId);
	}

	@AfterEach
	void cleanup() {
		List<Long> tenants = this.jdbcTemplate.queryForList("select id from lx_sys_tenant where tenant_code = ?",
				Long.class, this.code);
		for (long tenant : tenants) {
			this.jdbcTemplate
					.update(
					"delete from lx_sys_user_role where user_id in (select id from lx_sys_user where tenant_id = ?)",
					tenant);
			this.jdbcTemplate.update("""
				delete from lx_sys_role_resource where role_id in (select id from lx_sys_role where tenant_id = ?)
				""", tenant);
			for (String table : List.of("lx_sys_user_department", "lx_sys_department", "lx_sys_organization",
					"lx_sys_user",
				"lx_sys_role", "lx_sys_tenant_resource", "lx_notify_inbox", "lx_notify_receipt", "lx_notify_outbox")) {
				this.jdbcTemplate.update("delete from " + table + " where tenant_id = ?", tenant);
			}
			this.jdbcTemplate.update("delete from lx_sys_tenant where id = ?", tenant);
		}
		this.jdbcTemplate.update("delete from lx_sys_audit_outbox where event_json->>'actorId' = ?",
				Long.toString(this.operator));
		this.jdbcTemplate.update("delete from lx_tenant_provisioning where owner_user_id = ?", this.operator);
		this.jdbcTemplate.update("delete from lx_sys_product_package_resource where package_id = ?", this.packageId);
		this.jdbcTemplate.update("delete from lx_sys_product_package where id = ?", this.packageId);
		this.jdbcTemplate.update("delete from lx_sys_role_resource where role_id = ?", this.operatorRole);
		this.jdbcTemplate.update("delete from lx_sys_user_role where user_id = ?", this.operator);
		this.jdbcTemplate.update("delete from lx_sys_role where id = ?", this.operatorRole);
		this.jdbcTemplate.update("delete from lx_sys_user where id = ?", this.operator);
	}

	@Test
	void concurrentRequestsDeliverOneTenantOneAdminAndOneWelcomeWithoutGrantExpansion() throws Exception {
		ProvisionTenantCmd command = command(this.password);
		ProvisioningVO result;
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<ProvisioningVO> first = executor.submit(() -> provision(command));
			Future<ProvisioningVO> retry = executor.submit(() -> provision(command));

			result = first.get(30, TimeUnit.SECONDS);
			assertThat(retry.get(30, TimeUnit.SECONDS)).isEqualTo(result);
		}

		assertThat(result.packageId()).isEqualTo(this.packageId);
		String hash = this.jdbcTemplate.queryForObject("""
			select password_hash from lx_sys_user where id = ? and tenant_id = ?
			""", String.class, result.administratorId(), result.tenantId());
		assertThat(this.encoder.matches(this.password, hash)).isTrue();
		assertThat(this.jdbcTemplate.queryForList("""
			select resource_id from lx_sys_role_resource where role_id = ?
			""", Long.class, result.roleId())).containsExactlyInAnyOrder(1200L, 3500L);
		assertThat(this.jdbcTemplate.queryForObject("""
			select count(*) from lx_sys_user_department where tenant_id = ? and user_id = ? and department_id = ?
			""", Long.class, result.tenantId(), result.administratorId(), result.departmentId())).isOne();
		this.jdbcTemplate.update("""
			insert into lx_sys_tenant_resource(tenant_id, resource_id) values (?, 1201)
			""", result.tenantId());
		assertThat(this.permissions.snapshot(result.tenantId(), result.administratorId()).permissions())
			.containsExactlyInAnyOrder("system:user:list", "system:notification:list");
		this.dispatcher.dispatch(10);
		assertThat(this.jdbcTemplate.queryForObject("""
			select count(*) from lx_notify_inbox where tenant_id = ? and owner_user_id = ?
			""", Long.class, result.tenantId(), result.administratorId())).isOne();
		assertThat(this.jdbcTemplate.queryForObject("""
			select count(*) from lx_sys_audit_outbox
			where tenant_id = ? and event_json->>'operation' = 'system:tenant:create'
			""", Long.class, result.tenantId())).isOne();
		assertThat(this.jdbcTemplate.queryForObject("""
			select request_proof from lx_tenant_provisioning where request_id = ?
			""", String.class, this.request)).doesNotContain(this.password);
		assertThat(command.toString()).doesNotContain(this.password);
		assertThatThrownBy(() -> provision(command(UUID.randomUUID().toString())))
			.isInstanceOfSatisfying(ServiceException.class, error -> assertThat(error.getCode())
				.isEqualTo(ErrorCode.CONFLICT.getCode()));
	}

	@Test
	void welcomeFailureCompensatesAllWritesAndTheSameKeyCanThenSucceed() throws Exception {
		doThrow(new IllegalStateException("outbox unavailable"))
			.doCallRealMethod()
			.when(this.publisher)
			.enqueue(any());

		assertThatThrownBy(() -> provision(command(this.password))).hasMessage("outbox unavailable");

		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_tenant where tenant_code = ?",
				Long.class, this.code)).isZero();
		assertThat(this.jdbcTemplate.queryForObject("""
			select count(*) from lx_tenant_provisioning where request_id = ?
			""", Long.class, this.request)).isZero();
		assertThat(this.jdbcTemplate.queryForObject("""
			select count(*) from lx_sys_audit_outbox
			where event_json->>'actorId' = ? and event_json->>'outcome' = 'FAILURE'
			\s\sand event_json->>'operation' = 'system:tenant:provision'
			""", Long.class, Long.toString(this.operator))).isOne();
		assertThat(provision(command(this.password)).tenantId()).isPositive();
	}

	@Test
	void rejectsNonPlatformOperatorsAndStaleOrMissingGrants() throws Exception {
		assertThatThrownBy(() -> this.service.provision(this.request, command(this.password)))
				.isInstanceOf(ServiceException.class);

		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:user")) {
			actor.execute(() -> assertThatThrownBy(() -> this.service.provision(this.request, command(this.password)))
				.isInstanceOf(ServiceException.class));
		}
		this.jdbcTemplate.update("delete from lx_sys_role_resource where role_id = ? and resource_id = 3610",
				this.operatorRole);

		assertThatThrownBy(() -> provision(command(this.password))).isInstanceOf(ServiceException.class);
		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_tenant where tenant_code = ?",
				Long.class, this.code)).isZero();
	}

	@Test
	void rejectsPlatformWideModeEvenWhenTheOperatorHasAllThreeGrants() throws Exception {
		PermissionSnapshotDTO snapshot = this.permissions.snapshot(1L, this.operator);
		PermissionSnapshotDTO wide = new PermissionSnapshotDTO(
			this.operator,
			1L,
			snapshot.tenantCode(),
			List.of("ROLE_ADMIN"),
			snapshot.permissions(),
			snapshot.sessionVersion()
		);

		BusinessActor.executeAs(wide, () -> {
			assertThat(TenantContextHolder.require().platformWide()).isTrue();
			assertThatThrownBy(() -> this.service.provision(this.request, command(this.password)))
				.isInstanceOfSatisfying(ServiceException.class, error ->
					assertThat(error.getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
		});

		assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_sys_tenant where tenant_code = ?",
				Long.class, this.code)).isZero();
	}

	private ProvisionTenantCmd command(String secret) {
		return new ProvisionTenantCmd(this.code, "开通测试", this.packageId, "新组织", "administrator", secret);
	}

	private ProvisioningVO provision(ProvisionTenantCmd command) throws Exception {
		AtomicReference<ProvisioningVO> result = new AtomicReference<ProvisioningVO>();
		BusinessActor.executeAs(this.permissions.snapshot(1L, this.operator), () -> {
			LxTenant previous = TenantContextHolder.require();
			try {
				result.set(this.service.provision(this.request, command));
			}
			finally {
				assertThat(TenantContextHolder.require()).isEqualTo(previous);
			}
		});
		return result.get();
	}
}
