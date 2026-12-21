package com.lucidx.system.app;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.notify.NoticePublisher;
import com.lucidx.common.notify.NotificationDispatcher;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.ProvisionTenantCmd;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.service.TenantProvisioningService;
import com.lucidx.system.app.vo.ProvisioningVO;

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

    private final String code = "p" + operator;

    private final String password = UUID.randomUUID().toString();

    private final TenantProvisioningService service;

    private final PermissionQueryService permissions;

    private final NotificationDispatcher dispatcher;

    private final PasswordEncoder encoder;

    private final NoticePublisher publisher;

    @Autowired
    TenantProvisioningIntegrationTest(
        TenantProvisioningService service,
        PermissionQueryService permissions,
        NotificationDispatcher dispatcher,
        PasswordEncoder encoder,
        NoticePublisher publisher
    ) {
        this.service = service;
        this.permissions = permissions;
        this.dispatcher = dispatcher;
        this.encoder = encoder;
        this.publisher = publisher;
    }

    @BeforeEach
    void setup() {
        jdbcTemplate.update("""
            insert into lx_sys_user(id, tenant_id, username, password_hash) values (?, 1, ?, 'disabled')
            """, operator, code);
        jdbcTemplate.update("""
            insert into lx_sys_role(id, tenant_id, role_code, role_name, data_scope)
            values (?, 1, ?, '开通操作员', 'ALL')
            """, operatorRole, "P" + operator);
        jdbcTemplate.update("insert into lx_sys_user_role(user_id, role_id) values (?, ?)", operator, operatorRole);
        jdbcTemplate.update("""
            insert into lx_sys_role_resource(role_id, resource_id)
            select ?, id from lx_sys_resource where id in (1101, 1104, 3610)
            """, operatorRole);
        jdbcTemplate.update("""
            insert into lx_sys_product_package(id, package_code, package_name) values (?, ?, '开通测试')
            """, packageId, code);
        jdbcTemplate.update("""
            insert into lx_sys_product_package_resource(package_id, resource_id) values (?, 1200), (?, 3500)
            """, packageId, packageId);
    }

    @AfterEach
    void cleanup() {
        var tenants = jdbcTemplate.queryForList("select id from lx_sys_tenant where tenant_code = ?", Long.class, code);
        for (long tenant : tenants) {
            jdbcTemplate.update("delete from lx_sys_user_role where user_id in (select id from lx_sys_user where tenant_id = ?)", tenant);
            jdbcTemplate.update("""
                delete from lx_sys_role_resource where role_id in (select id from lx_sys_role where tenant_id = ?)
                """, tenant);
            for (String table : List.of("lx_sys_user_department", "lx_sys_department", "lx_sys_organization", "lx_sys_user",
                "lx_sys_role", "lx_sys_tenant_resource", "lx_notify_inbox", "lx_notify_receipt", "lx_notify_outbox")) {
                jdbcTemplate.update("delete from " + table + " where tenant_id = ?", tenant);
            }
            jdbcTemplate.update("delete from lx_sys_tenant where id = ?", tenant);
        }
        jdbcTemplate.update("delete from lx_sys_audit_outbox where event_json->>'actorId' = ?", Long.toString(operator));
        jdbcTemplate.update("delete from lx_tenant_provisioning where owner_user_id = ?", operator);
        jdbcTemplate.update("delete from lx_sys_product_package_resource where package_id = ?", packageId);
        jdbcTemplate.update("delete from lx_sys_product_package where id = ?", packageId);
        jdbcTemplate.update("delete from lx_sys_role_resource where role_id = ?", operatorRole);
        jdbcTemplate.update("delete from lx_sys_user_role where user_id = ?", operator);
        jdbcTemplate.update("delete from lx_sys_role where id = ?", operatorRole);
        jdbcTemplate.update("delete from lx_sys_user where id = ?", operator);
    }

    @Test
    void concurrentRequestsDeliverOneTenantOneAdminAndOneWelcomeWithoutGrantExpansion() throws Exception {
        var command = command(password);
        ProvisioningVO result;
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> provision(command));
            var retry = executor.submit(() -> provision(command));

            result = first.get(30, TimeUnit.SECONDS);
            assertThat(retry.get(30, TimeUnit.SECONDS)).isEqualTo(result);
        }

        assertThat(result.packageId()).isEqualTo(packageId);
        String hash = jdbcTemplate.queryForObject("""
            select password_hash from lx_sys_user where id = ? and tenant_id = ?
            """, String.class, result.administratorId(), result.tenantId());
        assertThat(encoder.matches(password, hash)).isTrue();
        assertThat(jdbcTemplate.queryForList("""
            select resource_id from lx_sys_role_resource where role_id = ?
            """, Long.class, result.roleId())).containsExactlyInAnyOrder(1200L, 3500L);
        assertThat(jdbcTemplate.queryForObject("""
            select count(*) from lx_sys_user_department where tenant_id = ? and user_id = ? and department_id = ?
            """, Long.class, result.tenantId(), result.administratorId(), result.departmentId())).isOne();
        jdbcTemplate.update("""
            insert into lx_sys_tenant_resource(tenant_id, resource_id) values (?, 1201)
            """, result.tenantId());
        assertThat(permissions.snapshot(result.tenantId(), result.administratorId()).permissions())
            .containsExactlyInAnyOrder("system:user:list", "system:notification:list");
        dispatcher.dispatch(10);
        assertThat(jdbcTemplate.queryForObject("""
            select count(*) from lx_notify_inbox where tenant_id = ? and owner_user_id = ?
            """, Long.class, result.tenantId(), result.administratorId())).isOne();
        assertThat(jdbcTemplate.queryForObject("""
            select count(*) from lx_sys_audit_outbox
            where tenant_id = ? and event_json->>'operation' = 'system:tenant:create'
            """, Long.class, result.tenantId())).isOne();
        assertThat(jdbcTemplate.queryForObject("""
            select request_proof from lx_tenant_provisioning where request_id = ?
            """, String.class, request)).doesNotContain(password);
        assertThat(command.toString()).doesNotContain(password);
        assertThatThrownBy(() -> provision(command(UUID.randomUUID().toString())))
            .isInstanceOfSatisfying(ServiceException.class, error -> assertThat(error.getCode()).isEqualTo(ErrorCode.CONFLICT.getCode()));
    }

    @Test
    void welcomeFailureCompensatesAllWritesAndTheSameKeyCanThenSucceed() throws Exception {
        doThrow(new IllegalStateException("outbox unavailable"))
            .doCallRealMethod()
            .when(publisher)
            .enqueue(any());

        assertThatThrownBy(() -> provision(command(password))).hasMessage("outbox unavailable");

        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_tenant where tenant_code = ?", Long.class, code)).isZero();
        assertThat(jdbcTemplate.queryForObject("""
            select count(*) from lx_tenant_provisioning where request_id = ?
            """, Long.class, request)).isZero();
        assertThat(jdbcTemplate.queryForObject("""
            select count(*) from lx_sys_audit_outbox
            where event_json->>'actorId' = ? and event_json->>'outcome' = 'FAILURE'
              and event_json->>'operation' = 'system:tenant:provision'
            """, Long.class, Long.toString(operator))).isOne();
        assertThat(provision(command(password)).tenantId()).isPositive();
    }

    @Test
    void rejectsNonPlatformOperatorsAndStaleOrMissingGrants() throws Exception {
        assertThatThrownBy(() -> service.provision(request, command(password))).isInstanceOf(ServiceException.class);

        try (var actor = new BusinessActor(jdbcTemplate, permissions, "system:user")) {
            actor.execute(() -> assertThatThrownBy(() -> service.provision(request, command(password)))
                .isInstanceOf(ServiceException.class));
        }
        jdbcTemplate.update("delete from lx_sys_role_resource where role_id = ? and resource_id = 3610", operatorRole);

        assertThatThrownBy(() -> provision(command(password))).isInstanceOf(ServiceException.class);
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_tenant where tenant_code = ?", Long.class, code)).isZero();
    }

    @Test
    void rejectsPlatformWideModeEvenWhenTheOperatorHasAllThreeGrants() throws Exception {
        var snapshot = permissions.snapshot(1L, operator);
        var wide = new PermissionSnapshotDTO(
            operator,
            1L,
            snapshot.tenantCode(),
            List.of("ROLE_ADMIN"),
            snapshot.permissions(),
            snapshot.sessionVersion()
        );

        BusinessActor.executeAs(wide, () -> {
            assertThat(TenantContextHolder.require().platformWide()).isTrue();
            assertThatThrownBy(() -> service.provision(request, command(password)))
                .isInstanceOfSatisfying(ServiceException.class, error ->
                    assertThat(error.getCode()).isEqualTo(ErrorCode.FORBIDDEN.getCode()));
        });

        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_tenant where tenant_code = ?", Long.class, code)).isZero();
    }

    private ProvisionTenantCmd command(String secret) {
        return new ProvisionTenantCmd(code, "开通测试", packageId, "新组织", "administrator", secret);
    }

    private ProvisioningVO provision(ProvisionTenantCmd command) throws Exception {
        var result = new AtomicReference<ProvisioningVO>();
        BusinessActor.executeAs(permissions.snapshot(1L, operator), () -> {
            var previous = TenantContextHolder.require();
            try {
                result.set(service.provision(request, command));
            } finally {
                assertThat(TenantContextHolder.require()).isEqualTo(previous);
            }
        });
        return result.get();
    }
}
