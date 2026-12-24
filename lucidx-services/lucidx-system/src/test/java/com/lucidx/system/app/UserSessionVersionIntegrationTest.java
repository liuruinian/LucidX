package com.lucidx.system.app;

import java.util.List;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.UserPasswordCmd;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.dto.UserUpdateCmd;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.service.UserMembershipService;
import com.lucidx.system.app.service.UserQueryService;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class UserSessionVersionIntegrationTest extends AbstractPersistenceIntegrationTest {

	private final UserCommandService commands;

	private final UserQueryService users;

	private final UserMembershipService memberships;

	private final PermissionQueryService permissions;


	@Autowired
	UserSessionVersionIntegrationTest(
			JdbcTemplate jdbcTemplate,
			UserCommandService commands,
			UserQueryService users,
			UserMembershipService memberships,
		PermissionQueryService permissions
	) {
		super(jdbcTemplate);
		this.commands = commands;
		this.users = users;
		this.memberships = memberships;
		this.permissions = permissions;
	}

	@Test
	void resetPasswordBumpsOnlyTheTargetUserVersion() {
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:user")) {
			LxTenant tenant = tenant(actor);
			UserPasswordCmd command = new UserPasswordCmd();
			command.setPassword("N3wPassw0rd!");

			TenantContextHolder.callWith(tenant, () -> {
				this.commands.resetPassword(actor.user(), command);
				return null;
			});

			assertThat(TenantContextHolder.callWith(tenant, () -> this.users.userSessionVersion(actor.user())))
					.isOne();
			assertThat(this.jdbcTemplate.queryForObject(
					"select session_version from lx_sys_tenant where id=?", Long.class, actor.tenant())).isZero();
		}
	}

	@Test
	void statusChangeBumpsOnlyTheTargetUserVersion() {
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:user")) {
			LxTenant tenant = tenant(actor);
			UserUpdateCmd command = new UserUpdateCmd();
			command.setId(actor.user());
			command.setStatus("DISABLED");

			TenantContextHolder.callWith(tenant, () -> {
				this.commands.update(command);
				return null;
			});

			assertThat(TenantContextHolder.callWith(tenant, () -> this.users.userSessionVersion(actor.user())))
					.isOne();
			assertThat(this.jdbcTemplate.queryForObject(
					"select session_version from lx_sys_tenant where id=?", Long.class, actor.tenant())).isZero();
		}
	}

	@Test
	void roleReplacementBumpsOnlyTheTargetUserVersion() {
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:user")) {
			LxTenant tenant = tenant(actor);
			long roleId = this.jdbcTemplate.queryForObject(
					"select role_id from lx_sys_user_role where user_id=?", Long.class, actor.user());
			UserRoleCmd command = new UserRoleCmd();
			command.setRoleIds(List.of());
			command.setExpectedRoleIds(List.of(roleId));

			TenantContextHolder.callWith(tenant, () -> {
				this.commands.bindRoles(actor.user(), command);
				return null;
			});

			assertThat(TenantContextHolder.callWith(tenant, () -> this.users.userSessionVersion(actor.user())))
					.isOne();
			assertThat(this.jdbcTemplate.queryForObject(
					"select session_version from lx_sys_tenant where id=?", Long.class, actor.tenant())).isZero();
		}
	}

	@Test
	void membershipReplacementBumpsOnlyTheTargetUserVersion() {
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:user")) {
			long organization = 99001L;
			long department = 99002L;
			this.jdbcTemplate.update("insert into lx_sys_organization"
					+ "(id,tenant_id,organization_code,organization_name) values(?,?,'SESSION','会话测试')",
					organization, actor.tenant());
			this.jdbcTemplate.update("insert into lx_sys_department"
					+ "(id,tenant_id,organization_id,department_code,department_name) values(?,?,?,'DEPT','部门')",
					department, actor.tenant(), organization);
			try {
				LxTenant tenant = tenant(actor);
				com.lucidx.system.app.dto.UserMembershipCmd command =
						new com.lucidx.system.app.dto.UserMembershipCmd(department, List.of(department), List.of());

				TenantContextHolder.callWith(tenant, () -> {
					this.memberships.replace(actor.user(), command);
					return null;
				});

				assertThat(TenantContextHolder.callWith(tenant, () -> this.users.userSessionVersion(actor.user())))
						.isOne();
				assertThat(this.jdbcTemplate.queryForObject(
						"select session_version from lx_sys_tenant where id=?", Long.class, actor.tenant())).isZero();
			}
			finally {
				this.jdbcTemplate.update("delete from lx_sys_user_department where user_id=?", actor.user());
				this.jdbcTemplate.update("delete from lx_sys_department where id=?", department);
				this.jdbcTemplate.update("delete from lx_sys_organization where id=?", organization);
			}
		}
	}

	@Test
	void permissionSnapshotCarriesTheUserSessionVersion() {
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:user")) {
			this.jdbcTemplate.update("update lx_sys_user set user_session_version=7 where id=?", actor.user());

			PermissionSnapshotDTO snapshot = this.permissions.snapshot(actor.tenant(), actor.user());

			assertThat(snapshot.userSessionVersionOrZero()).isEqualTo(7L);
		}
	}

	private LxTenant tenant(BusinessActor actor) {
		long version = this.jdbcTemplate.queryForObject(
				"select session_version from lx_sys_tenant where id=?", Long.class, actor.tenant());
		return LxTenant.of(actor.tenant(), "it-" + actor.tenant(), IsolationMode.ROW, version);
	}
}
