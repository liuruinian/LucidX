package com.lucidx.system.app;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.service.ResourceQueryService;

import static org.assertj.core.api.Assertions.assertThat;

@Transactional
class ExtensionLifecycleIntegrationTest extends AbstractPersistenceIntegrationTest {
    private static final LxTenant TENANT = LxTenant.of(9096L, "extension-fixture", IsolationMode.ROW, 0L);

    @Autowired
    private ResourceQueryService resources;

    @Autowired
    private PermissionQueryService permissions;

    @AfterEach
    void clearIdentity() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void archivedExtensionGrantsCannotResurfaceInNewSnapshotsOrOldTokenNavigation() {
        jdbcTemplate.execute("""
            insert into lx_sys_tenant (id, tenant_code, tenant_name) values (9096, 'extension-fixture', '扩展回退');
            insert into lx_sys_user (id, tenant_id, username, password_hash) values (90961, 9096, 'archived', 'disabled');
            insert into lx_sys_role (id, tenant_id, role_code, role_name) values (90962, 9096, 'AUDITOR', '查看');
            insert into lx_sys_user_role values (90961, 90962);
            insert into lx_sys_resource (id, parent_id, resource_type, scope, resource_code, resource_name, perms) values
              (990000, 0, 'DIR', 'T', 'extension:archived', '扩展', null),
              (990001, 990000, 'MENU', 'T', 'system:archived:list', '查询', 'system:archived:list'),
              (990002, 990001, 'BUTTON', 'T', 'system:archived:add', '新增', 'system:archived:add');
            insert into lx_sys_tenant_resource select 9096, id from lx_sys_resource where id in (1200, 990001, 990002);
            insert into lx_sys_role_resource select 90962, resource_id from lx_sys_tenant_resource where tenant_id = 9096;
            """);
        var identity = new TestingAuthenticationToken("archived", null, "system:user:list", "system:archived:list");
        SecurityContextHolder.getContext().setAuthentication(identity);

        var snapshot = permissions.snapshot(9096, 90961);
        var nav = TenantContextHolder.callWith(TENANT, resources::nav);

        assertThat(snapshot.permissions()).containsExactly("system:user:list");
        assertThat(nav).extracting(node -> node.getResourceCode()).doesNotContain("extension:archived");
        assertThat(nav).isNotEmpty();
        var retained = jdbcTemplate.queryForList("select resource_id from lx_sys_role_resource where role_id = 90962", Long.class);
        assertThat(retained).containsAll(List.of(990001L, 990002L));
    }
}
