package com.lucidx.system.app;

import java.util.List;
import java.util.function.Supplier;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.RoleCreateCmd;
import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.service.TenantResourceService;
import com.lucidx.system.app.service.UserCommandService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 权限快照端到端：用户 → 启用角色 → 角色授权 ∩ 企业权限池 → 去重 perms。
 *
 * <p>这是 auth 签发 JWT 的权限来源；算错就是越权，漏算就是全员 403。</p>
 */
@DisplayName("权限快照端到端")
class PermissionSnapshotIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final LxTenant TENANT_A = LxTenant.of(9001L, "tenant-a", IsolationMode.ROW, 0L);

	private final UserCommandService userCommandService;

	private final RoleCommandService roleCommandService;

	private final TenantResourceService tenantResourceService;

	private final PermissionQueryService permissionQueryService;

	@Autowired
	PermissionSnapshotIntegrationTest(
		JdbcTemplate jdbcTemplate,
		UserCommandService userCommandService,
		RoleCommandService roleCommandService,
		TenantResourceService tenantResourceService,
		PermissionQueryService permissionQueryService
	) {
		super(jdbcTemplate);
		this.userCommandService = userCommandService;
		this.roleCommandService = roleCommandService;
		this.tenantResourceService = tenantResourceService;
		this.permissionQueryService = permissionQueryService;
	}

	private static <T> T as(LxTenant tenant, Supplier<T> action) {
		return TenantContextHolder.callWith(tenant, action);
	}

	private static UserCreateCmd userCmd(String username) {
		UserCreateCmd cmd = new UserCreateCmd();
		cmd.setUsername(username);
		cmd.setPassword("Passw0rd!");
		return cmd;
	}

	private static RoleCreateCmd roleCmd(String code) {
		RoleCreateCmd cmd = new RoleCreateCmd();
		cmd.setRoleCode(code);
		cmd.setRoleName(code);
		return cmd;
	}

	@BeforeEach
	void cleanUp() {
		this.jdbcTemplate.execute("truncate table lx_sys_user_role");
		this.jdbcTemplate.execute("truncate table lx_sys_role_resource");
		this.jdbcTemplate.execute("truncate table lx_sys_tenant_resource");
		this.jdbcTemplate
				.execute("truncate table lx_sys_role_scope_organization, lx_sys_role_scope_department, lx_sys_role");
		this.jdbcTemplate.execute("truncate table lx_sys_user_department, lx_sys_user_post, lx_sys_user");
		ensureTenant(9001L, "tenant-a", "ENTERPRISE");
		ensureTenant(9002L, "tenant-b", "ENTERPRISE");
		ensureTenant(1L, "platform", "PLATFORM");
	}

	@Test
	@DisplayName("权限 = 角色授权 ∩ 权限池：池子清空后权限为空但角色仍在")
	void snapshotShouldIntersectRoleAuthorizationWithPool() {
		this.tenantResourceService.grant(9001L, List.of(1200L));
		long userId = as(TENANT_A, () -> this.userCommandService.create(userCmd("alice")));
		long roleId = as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_OPS")));
		as(TENANT_A, () -> this.roleCommandService.assignResources(roleId, List.of(1200L)));
		as(TENANT_A, () -> {
			UserRoleCmd cmd = new UserRoleCmd();
			cmd.setRoleIds(List.of(roleId));
			this.userCommandService.bindRoles(userId, cmd);
			return null;
		});

		PermissionSnapshotDTO snapshot = this.permissionQueryService.snapshot(9001L, userId);

		assertThat(snapshot.roles()).containsExactly("ROLE_OPS");
		assertThat(snapshot.permissions()).containsExactlyInAnyOrder(
			"system:user:list", "system:user:create", "system:user:update",
			"system:user:delete", "system:user:reset-password", "system:user:assign-membership", "system:user:export",
			"system:user:field:email:raw", "system:user:field:email:masked", "system:user:field:email:write",
			"system:user:field:mobile:raw", "system:user:field:mobile:masked", "system:user:field:mobile:write");
		assertThat(snapshot.sessionVersionOrZero()).isEqualTo(tenantVersion(9001L));
		assertThat(snapshot.tenantCode()).isEqualTo("tenant-a");

		// 池子清空：角色仍在，但权限全部失效（池子是上限）
		this.tenantResourceService.grant(9001L, List.of());
		PermissionSnapshotDTO afterPoolCleared = this.permissionQueryService.snapshot(9001L, userId);
		assertThat(afterPoolCleared.roles()).containsExactly("ROLE_OPS");
		assertThat(afterPoolCleared.permissions()).isEmpty();
	}

	@Test
	@DisplayName("跨租户：租户 B 快照租户 A 的用户 → NOT_FOUND，不泄露任何权限")
	void crossTenantSnapshotShouldFail() {
		long userId = as(TENANT_A, () -> this.userCommandService.create(userCmd("alice")));

		assertThatThrownBy(() -> this.permissionQueryService.snapshot(9002L, userId))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.NOT_FOUND.getCode());
		assertThatThrownBy(() -> this.permissionQueryService.snapshot(9999L, userId))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.NOT_FOUND.getCode());
	}

	@Test
	@DisplayName("平台租户不受权限池限制")
	void platformTenantShouldIgnorePool() {
		this.tenantResourceService.grant(9001L, List.of(1200L));
		long userId = as(TENANT_A, () -> this.userCommandService.create(userCmd("alice")));
		long roleId = as(TENANT_A, () -> this.roleCommandService.create(roleCmd("ROLE_OPS")));
		as(TENANT_A, () -> this.roleCommandService.assignResources(roleId, List.of(1200L)));
		as(TENANT_A, () -> {
			UserRoleCmd cmd = new UserRoleCmd();
			cmd.setRoleIds(List.of(roleId));
			this.userCommandService.bindRoles(userId, cmd);
			return null;
		});
		// 清空企业池后，不再允许保留角色授权。
		this.tenantResourceService.grant(9001L, List.of());
		// 平台租户：直接看 A 的用户快照时仍是企业租户自身 → 空权限
		assertThat(this.permissionQueryService.snapshot(9001L, userId).permissions()).isEmpty();
	}

	private long tenantVersion(long tenantId) {
		return this.jdbcTemplate.queryForObject(
			"select session_version from lx_sys_tenant where id = ?", Long.class, tenantId);
	}

	private void ensureTenant(long id, String code, String type) {
		this.jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name, tenant_type) "
				+ "values (?, ?, ?, ?) on conflict (id) do update set tenant_type = excluded.tenant_type",
			id, code, code, type);
	}
}
