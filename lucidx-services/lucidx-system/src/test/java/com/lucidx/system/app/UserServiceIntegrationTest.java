package com.lucidx.system.app;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.dto.UserPageQuery;
import com.lucidx.system.app.dto.UserPasswordCmd;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.dto.UserUpdateCmd;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.service.UserQueryService;
import com.lucidx.system.app.vo.UserVO;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 用户域端到端验收：真实 PG + 真实租户拦截器 + 真实 BCrypt。
 */
@DisplayName("用户域端到端")
class UserServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final LxTenant TENANT_A = LxTenant.of(9001L, "tenant-a", IsolationMode.ROW, 0L);
	private static final LxTenant TENANT_B = LxTenant.of(9002L, "tenant-b", IsolationMode.ROW, 0L);

	private final UserCommandService userCommandService;

	private final UserQueryService userQueryService;

	private final UserGateway users;

	private final PasswordEncoder passwordEncoder;

	@Autowired
	UserServiceIntegrationTest(
		JdbcTemplate jdbcTemplate,
		UserCommandService userCommandService,
		UserQueryService userQueryService,
		UserGateway users,
		PasswordEncoder passwordEncoder
	) {
		super(jdbcTemplate);
		this.userCommandService = userCommandService;
		this.userQueryService = userQueryService;
		this.users = users;
		this.passwordEncoder = passwordEncoder;
	}

	private static <T> T as(LxTenant tenant, Supplier<T> action) {
		return TenantContextHolder.callWith(tenant, action);
	}

	private static UserCreateCmd userCmd(String username, String password) {
		UserCreateCmd cmd = new UserCreateCmd();
		cmd.setUsername(username);
		cmd.setPassword(password);
		cmd.setNickname(username + "-nick");
		return cmd;
	}

	@BeforeEach
	void cleanUp() {
		this.jdbcTemplate.execute("truncate table lx_sys_user_role");
		this.jdbcTemplate.execute("truncate table lx_sys_user_department, lx_sys_user_post, lx_sys_user");
		// bindRoles 会递增租户会话版本，需要租户行存在
		ensureTenant(9001L, "tenant-a");
		ensureTenant(9002L, "tenant-b");
		this.jdbcTemplate.update("update lx_sys_tenant set max_users = null where id in (9001, 9002)");
	}

	@Test
	void createReservesTheLastAccountOnceEvenWithConcurrentRequests() throws Exception {
		this.jdbcTemplate.update("update lx_sys_tenant set max_users = 1 where id = 9001");
		CyclicBarrier start = new CyclicBarrier(2);
		try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
			Future<Integer> first = workers.submit(() -> createAtBarrier(start, "racer_a"));
			Future<Integer> second = workers.submit(() -> createAtBarrier(start, "racer_b"));
			assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
				.containsExactlyInAnyOrder(0, ErrorCode.OPERATION_REJECTED.getCode());
		}
		assertThat(as(TENANT_A, () -> this.userQueryService.page(new UserPageQuery()).total())).isOne();
		assertThat(as(TENANT_B, () -> this.userCommandService.create(sample("other_org")))).isPositive();
	}

	private int createAtBarrier(CyclicBarrier start, String name) throws Exception {
		start.await(10, TimeUnit.SECONDS);
		try {
			as(TENANT_A, () -> this.userCommandService.create(sample(name)));
			return 0;
		}
		catch (ServiceException failure) {
			return failure.getCode();
		}
	}

	private static UserCreateCmd sample(String name) {
		return userCmd(name, UUID.randomUUID().toString());
	}

	@Test
	void savingTheSameRolesDoesNotExpireTenantSessions() {
		long userId = as(TENANT_A, () -> this.userCommandService.create(sample("no_change")));
		long before = tenantVersion(9001L);
		UserRoleCmd empty = new UserRoleCmd();
		empty.setRoleIds(List.of());
		TenantContextHolder.runWith(TENANT_A, () -> this.userCommandService.bindRoles(userId, empty));
		assertThat(tenantVersion(9001L)).isEqualTo(before);
	}

	@Test
	void creatingUsersInTheGlobalViewIsExplicitlyRejected() {
		LxTenant overview = LxTenant.platformWide(1L, "platform", 0L);
		assertThatThrownBy(() -> as(overview, () -> this.userCommandService.create(sample("global_create"))))
				.isInstanceOfSatisfying(ServiceException.class, error ->
					assertThat(error.getCode()).isEqualTo(ErrorCode.CROSS_TENANT_DENIED.getCode()));
	}

	@ParameterizedTest
	@ValueSource(strings = {"DISABLED", " disabled "})
	void currentAccountCannotBeDisabledOrDeletedByItsOwnOperator(String status) {
		long id = as(TENANT_A, () -> this.userCommandService.create(sample("signed_in")));
		Jwt actor = Jwt.withTokenValue(UUID.randomUUID().toString())
			.header("alg", "RS256").subject(Long.toString(id)).build();
		SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(actor, List.of()));
		try {
			UserUpdateCmd profile = new UserUpdateCmd();
			profile.setId(id);
			profile.setStatus(status);
			assertThatThrownBy(() -> TenantContextHolder.runWith(TENANT_A,
					() -> this.userCommandService.update(profile))).isInstanceOfSatisfying(ServiceException.class,
						error -> assertThat(error.getCode()).isEqualTo(ErrorCode.OPERATION_REJECTED.getCode()));
			assertThatThrownBy(() -> TenantContextHolder.runWith(TENANT_A,
					() -> this.userCommandService.delete(id))).isInstanceOfSatisfying(ServiceException.class,
						error -> assertThat(error.getCode()).isEqualTo(ErrorCode.OPERATION_REJECTED.getCode()));
		}
		finally {
			SecurityContextHolder.clearContext();
		}
		assertThat(as(TENANT_A, () -> this.userQueryService.detail(id)).getStatus()).isEqualTo("ACTIVE");
	}

	@Test
	void unchangedStatusDoesNotInvalidateSessionsAfterNormalization() {
		long id = as(TENANT_A, () -> this.userCommandService.create(sample("stable_member")));
		long version = tenantVersion(TENANT_A.tenantId());
		UserUpdateCmd profile = new UserUpdateCmd();
		profile.setId(id);
		profile.setStatus(" active ");
		profile.setNickname("仅更新昵称");
		TenantContextHolder.runWith(TENANT_A, () -> this.userCommandService.update(profile));
		assertThat(as(TENANT_A, () -> this.userQueryService.detail(id).getNickname())).isEqualTo("仅更新昵称");
		assertThat(tenantVersion(TENANT_A.tenantId())).isEqualTo(version);
	}

	@Test
	void staleProfileAndPasswordWritesCannotAffectTheReplacementAccount() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			long id = this.userCommandService.create(sample("reused_login"));
			User stale = this.users.findById(id).orElseThrow();
			this.userCommandService.delete(id);
			long replacement = this.userCommandService.create(sample("reused_login"));
			User current = this.users.findById(replacement).orElseThrow();
			assertThatThrownBy(() -> this.users.update(stale)).isInstanceOfSatisfying(ServiceException.class,
					ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode()));
			assertThatThrownBy(() -> this.users.updatePassword(id, stale.getPasswordHash()))
				.isInstanceOfSatisfying(ServiceException.class,
					ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode()));
			assertThatThrownBy(() -> this.userCommandService.delete(id))
				.isInstanceOfSatisfying(ServiceException.class,
					ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode()));
			assertThat(this.users.findById(replacement).orElseThrow().getPasswordHash()
				.equals(current.getPasswordHash())).isTrue();
		});
	}

	@Test
	void concurrentDuplicateAtTheUniqueIndexIsReportedAsAConflict() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			long id = this.userCommandService.create(sample("same_login"));
			User stored = this.users.findById(id).orElseThrow();
			User second = User.create(id + 1, stored.getUsername(), stored.getPasswordHash(), null, null, null);
			assertThatThrownBy(() -> this.users.insert(second)).hasCauseInstanceOf(DuplicateKeyException.class)
				.isInstanceOfSatisfying(ServiceException.class,
					ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.CONFLICT.getCode()));
			assertThat(this.users.accountQuota(false).used()).isOne();
		});
	}

	@Test
	void managementProjectionExcludesPersonalDataFromDiagnosticText() {
		UserGateway.PageItem row = new UserGateway.PageItem(42L, "qa.operator", "测试用户",
				"member@example.org", "123456", "ACTIVE", "example", "示例企业");
		assertThat(row.toString()).isEqualTo("UserPageItem[id=42]");
	}

	@Test
	void managementPageHonorsWhitelistedSortingAndFallsBackForUnknownColumns() {
		as(TENANT_A, () -> this.userCommandService.create(sample("zulu")));
		as(TENANT_A, () -> this.userCommandService.create(sample("alpha")));
		UserPageQuery ascending = new UserPageQuery();
		ascending.setOrderBy("username");
		ascending.setOrderDirection("ASC");
		assertThat(as(TENANT_A, () -> this.userQueryService.page(ascending)).records())
			.extracting(UserVO::getUsername)
			.containsExactly("alpha", "zulu");

		UserPageQuery descending = new UserPageQuery();
		descending.setOrderBy("username");
		descending.setOrderDirection("DESC");
		assertThat(as(TENANT_A, () -> this.userQueryService.page(descending)).records())
			.extracting(UserVO::getUsername)
			.containsExactly("zulu", "alpha");

		UserPageQuery invalid = new UserPageQuery();
		invalid.setOrderBy("username; drop table lx_sys_user");
		assertThat(as(TENANT_A, () -> this.userQueryService.page(invalid)).records())
			.extracting(UserVO::getUsername)
			.containsExactly("alpha", "zulu");
	}

	@Test
	void accountQuotaRequiresAnExistingSingleTenant() {
		LxTenant overview = LxTenant.platformWide(1L, "platform", 0L);
		assertThatThrownBy(() -> as(overview, () -> this.users.accountQuota(false)))
			.isInstanceOfSatisfying(ServiceException.class,
				ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.CROSS_TENANT_DENIED.getCode()));
		LxTenant missing = LxTenant.of(987654321L, "absent-account-quota", IsolationMode.ROW, 0L);
		assertThatThrownBy(() -> as(missing, () -> this.users.accountQuota(false)))
			.isInstanceOfSatisfying(ServiceException.class,
				ex -> assertThat(ex.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode()));
	}

	@Test
	void resetOnlyChangesThePasswordAndRejectsValuesAboveTheBcryptByteLimit() {
		long id = as(TENANT_A, () -> this.userCommandService.create(sample("temporary_account")));
		long version = tenantVersion(9001L);
		UserPasswordCmd request = new UserPasswordCmd();
		request.setPassword("临".repeat(25));
		assertThatThrownBy(() -> TenantContextHolder.runWith(TENANT_A,
				() -> this.userCommandService.resetPassword(id, request)))
			.isInstanceOfSatisfying(ServiceException.class,
				error -> assertThat(error.getCode()).isEqualTo(ErrorCode.PARAM_INVALID.getCode()));
		request.setPassword(UUID.randomUUID().toString());
		TenantContextHolder.runWith(TENANT_A, () -> this.userCommandService.resetPassword(id, request));
		assertThat(as(TENANT_A, () -> this.userQueryService.detail(id)).getNickname())
				.isEqualTo("temporary_account-nick");
		assertThat(tenantVersion(9001L)).isEqualTo(version);
	}

	@Test
	void disabledAccountStillUsesCapacityUntilDeletedAndFiltersDoNotChangeQuota() {
		this.jdbcTemplate.update("update lx_sys_tenant set max_users = 1 where id = 9001");
		long id = as(TENANT_A, () -> this.userCommandService.create(sample("quota_check")));
		UserUpdateCmd disable = new UserUpdateCmd();
		disable.setId(id);
		disable.setStatus("DISABLED");
		TenantContextHolder.runWith(TENANT_A, () -> this.userCommandService.update(disable));
		UserPageQuery active = new UserPageQuery();
		active.setStatus("ACTIVE");
		assertThat(as(TENANT_A, () -> this.userQueryService.page(active)).total()).isZero();
		assertThat(as(TENANT_A, () -> this.userQueryService.managementPage(active)).usedAccounts()).isEqualTo(1L);
		assertThat(as(TENANT_A, () -> this.userQueryService.managementPage(active)).maxUsers()).isOne();
		assertThatThrownBy(() -> as(TENANT_A, () -> this.userCommandService.create(sample("too_many"))))
				.isInstanceOfSatisfying(ServiceException.class, error ->
					assertThat(error.getCode()).isEqualTo(ErrorCode.OPERATION_REJECTED.getCode()));
		TenantContextHolder.runWith(TENANT_A, () -> this.userCommandService.delete(id));
		assertThat(as(TENANT_A, () -> this.userCommandService.create(sample("replacement")))).isPositive();
	}

	@Test
	void pageTreatsSearchWildcardsAndBackslashesAsLiteralText() {
		UserCreateCmd special = sample("alice_test");
		special.setNickname("进度 50%\\审核");
		long id = as(TENANT_A, () -> this.userCommandService.create(special));
		as(TENANT_A, () -> this.userCommandService.create(sample("aliceXtest")));
		UserPageQuery query = new UserPageQuery();
		for (String keyword : List.of("_", "%", "\\", " ALICE_T ", "进度 50%\\审")) {
			query.setKeyword(keyword);
			assertThat(as(TENANT_A, () -> this.userQueryService.page(query)).records())
				.as("keyword %s", keyword).singleElement().satisfies(row -> assertThat(row.getId()).isEqualTo(id));
		}
	}

	@Test
	void overviewIdentifiesTheTenantForDuplicateNamesAndDoesNotExposeContactsOrWriteAccess() {
		as(TENANT_A, () -> this.userCommandService.create(sample("shared_name")));
		long foreign = as(TENANT_B, () -> this.userCommandService.create(sample("shared_name")));
		LxTenant overview = LxTenant.platformWide(1L, "platform", 0L);
		UserPageQuery query = new UserPageQuery();
		query.setKeyword("tenant-b");
		assertThat(as(overview, () -> this.userQueryService.managementPage(query)).readOnly()).isTrue();
		assertThat(as(overview, () -> this.userQueryService.page(query)).records()).singleElement()
				.satisfies(row -> {
					assertThat(row.getId()).isEqualTo(foreign);
					assertThat(row.getTenantCode()).isEqualTo("tenant-b");
					assertThat(row.getEmail()).isNull();
				});
		assertThat(as(TENANT_A, () -> this.userQueryService.page(query)).total()).isZero();
		assertThatThrownBy(() -> TenantContextHolder.runWith(overview,
				() -> this.userCommandService.delete(foreign))).isInstanceOf(ServiceException.class);
		assertThat(as(TENANT_B, () -> this.userQueryService.detail(foreign)).getUsername())
				.isEqualTo("shared_name");
	}

	@Test
	void roleBindingRejectsStaleSetsAndNewDisabledRolesWithoutLosingCurrentRoles() {
		long id = as(TENANT_A, () -> this.userCommandService.create(sample("member")));
		this.jdbcTemplate.update("""
			insert into lx_sys_role(id, tenant_id, role_code, role_name, status) values
				(990021, 9001, 'ALLOWED', '可用角色', 'ACTIVE'),
				(990022, 9001, 'PAUSED', '停用角色', 'DISABLED')
			""");
		try {
			UserRoleCmd cmd = new UserRoleCmd();
			cmd.setRoleIds(List.of(990021L));
			cmd.setExpectedRoleIds(List.of());
			TenantContextHolder.runWith(TENANT_A, () -> this.userCommandService.bindRoles(id, cmd));
			long version = tenantVersion(9001L);
			cmd.setRoleIds(List.of());
			assertThatThrownBy(() -> TenantContextHolder.runWith(TENANT_A,
					() -> this.userCommandService.bindRoles(id, cmd)))
					.isInstanceOfSatisfying(ServiceException.class, error ->
						assertThat(error.getCode()).isEqualTo(ErrorCode.CONFLICT.getCode()));
			cmd.setExpectedRoleIds(List.of(990021L));
			cmd.setRoleIds(List.of(990022L));
			assertThatThrownBy(() -> TenantContextHolder.runWith(TENANT_A,
					() -> this.userCommandService.bindRoles(id, cmd))).isInstanceOf(ServiceException.class);
			assertThat(as(TENANT_A, () -> this.userQueryService.roleBindings(id)).roles())
					.singleElement().satisfies(role -> assertThat(role.roleCode()).isEqualTo("ALLOWED"));
			assertThatThrownBy(() -> as(TENANT_B, () -> this.userQueryService.roleBindings(id)))
					.isInstanceOf(ServiceException.class);
			assertThat(tenantVersion(9001L)).isEqualTo(version);
		}
		finally {
			this.jdbcTemplate.update("delete from lx_sys_user_role where user_id = ?", id);
			this.jdbcTemplate.update("delete from lx_sys_role where id in (990021, 990022)");
		}
	}

	@Test
	@DisplayName("建用户：密码只落哈希，认证快照能取到且 BCrypt 校验通过")
	void createShouldStoreBcryptHashOnly() {
		long userId = as(TENANT_A, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!")));

		String storedHash = this.jdbcTemplate.queryForObject(
			"select password_hash from lx_sys_user where id = ?", String.class, userId);
		assertThat(storedHash).startsWith("$2").doesNotContain("Passw0rd!");
		assertThat(this.passwordEncoder.matches("Passw0rd!", storedHash)).isTrue();

		UserAuthSnapshotDTO auth = this.userQueryService.snapshotForAuthentication("tenant-a", "alice");
		assertThat(auth.userId()).isEqualTo(userId);
		assertThat(auth.tenantId()).isEqualTo(9001L);
		assertThat(auth.tenantCode()).isEqualTo("tenant-a");
		assertThat(auth.active()).isTrue();
		assertThat(auth.toString()).doesNotContain("$2");
	}

	@Test
	@DisplayName("同租户用户名唯一、跨租户可同名")
	void usernameShouldBeUniquePerTenant() {
		as(TENANT_A, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!")));

		assertThatThrownBy(() -> as(TENANT_A, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!"))))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.CONFLICT.getCode());

		long otherTenantUserId = as(TENANT_B, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!")));
		assertThat(this.userQueryService.snapshotById(otherTenantUserId).tenantCode()).isEqualTo("tenant-b");
	}

	@Test
	@DisplayName("修改基本资料保留未提交的敏感字段，状态可停用")
	void updateShouldOverwriteProfile() {
		long userId = as(TENANT_A, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!")));

		UserUpdateCmd cmd = new com.lucidx.system.app.dto.UserUpdateCmd();
		cmd.setId(userId);
		this.jdbcTemplate.update("update lx_sys_user set email='alice@example.com', mobile='13800000000' where id=?",
				userId);
		cmd.setNickname("爱丽丝");
		cmd.setStatus("DISABLED");
		as(TENANT_A, () -> {
			this.userCommandService.update(cmd);
			return null;
		});

		UserVO detail = as(TENANT_A, () -> this.userQueryService.detail(userId));
		assertThat(detail.getNickname()).isEqualTo("爱丽丝");
		assertThat(detail.getEmail()).isNull();
		assertThat(this.jdbcTemplate.queryForObject("select email from lx_sys_user where id=?", String.class, userId))
				.isEqualTo("alice@example.com");
		assertThat(this.jdbcTemplate.queryForObject("select mobile from lx_sys_user where id=?", String.class, userId))
				.isEqualTo("13800000000");
		assertThat(detail.getStatus()).isEqualTo(LxConstants.STATUS_DISABLED);
	}

	@Test
	@DisplayName("重置密码：旧密码失效、新密码生效")
	void resetPasswordShouldReplaceHash() {
		long userId = as(TENANT_A, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!")));

		UserPasswordCmd cmd = new UserPasswordCmd();
		cmd.setPassword("N3wPassw0rd!");
		as(TENANT_A, () -> {
			this.userCommandService.resetPassword(userId, cmd);
			return null;
		});

		String hash = this.jdbcTemplate.queryForObject(
			"select password_hash from lx_sys_user where id = ?", String.class, userId);
		assertThat(this.passwordEncoder.matches("N3wPassw0rd!", hash)).isTrue();
		assertThat(this.passwordEncoder.matches("Passw0rd!", hash)).isFalse();
	}

	@Test
	@DisplayName("绑定角色：关系落库、去重生效，仅用户会话版本 +1")
	void bindRolesShouldPersistAndBumpUserVersion() {
		this.jdbcTemplate.update("""
			insert into lx_sys_role(id, tenant_id, role_code, role_name)
			values (10, 9001, 'TEST_ONE', '用户角色一'), (20, 9001, 'TEST_TWO', '用户角色二')
			""");
		try {
			long userId = as(TENANT_A, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!")));
			long tenantBefore = tenantVersion(9001L);

			UserRoleCmd cmd = new UserRoleCmd();
			cmd.setRoleIds(List.of(10L, 20L, 10L));
			as(TENANT_A, () -> {
				this.userCommandService.bindRoles(userId, cmd);
				return null;
			});

			assertThat(this.jdbcTemplate.queryForList(
				"select role_id from lx_sys_user_role where user_id = ? order by role_id",
				Long.class, userId)).containsExactly(10L, 20L);
			assertThat(tenantVersion(9001L)).isEqualTo(tenantBefore);
			assertThat(as(TENANT_A, () -> this.userQueryService.userSessionVersion(userId))).isOne();
			assertThat(as(TENANT_A, () -> this.userQueryService.detail(userId)).getRoleIds())
				.containsExactly(10L, 20L);
		}
		finally {
			this.jdbcTemplate
					.update("delete from lx_sys_role where tenant_id = ? and role_code in ('TEST_ONE', 'TEST_TWO')",
					9001L);
		}
	}

	@Test
	void bindingForeignOrMissingRolesPreservesExistingGrantsAndSessionVersion() {
		long user = as(TENANT_A, () -> this.userCommandService
				.create(userCmd("operator", java.util.UUID.randomUUID().toString())));
		long before = tenantVersion(TENANT_A.tenantId());
		this.jdbcTemplate.update("""
			insert into lx_sys_role(id, tenant_id, role_code, role_name)
			values (990011, 9001, 'FIXTURE_A', '本租户'), (990012, 9002, 'FIXTURE_B', '其他租户')
			""");
		this.jdbcTemplate.update("insert into lx_sys_user_role(user_id, role_id) values (?, 990011)", user);

		try {
			for (long invalid : new long[]{990012L, 990013L}) {
				UserRoleCmd assignment = new UserRoleCmd();
				assignment.setRoleIds(List.of(990011L, invalid));

				assertThatThrownBy(() -> TenantContextHolder.runWith(TENANT_A, () -> this.userCommandService
						.bindRoles(user, assignment)))
					.isInstanceOfSatisfying(ServiceException.class, error ->
						assertThat(error.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode()));

				assertThat(tenantVersion(TENANT_A.tenantId())).isEqualTo(before);
				assertThat(this.jdbcTemplate.queryForList(
					"select role_id from lx_sys_user_role where user_id = ?", Long.class, user
				)).containsExactly(990011L);
			}
		}
		finally {
			this.jdbcTemplate.update("delete from lx_sys_user_role where user_id = ?", user);
			this.jdbcTemplate.update("delete from lx_sys_role where id in (990011, 990012)");
		}
	}

	@Test
	@DisplayName("跨租户访问：tenant-b 查不到 tenant-a 的用户，也不能改它的角色绑定")
	void otherTenantShouldNotTouchUser() {
		long userA = as(TENANT_A, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!")));

		assertThatThrownBy(() -> as(TENANT_B, () -> this.userQueryService.detail(userA)))
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.NOT_FOUND.getCode());

		UserRoleCmd cmd = new UserRoleCmd();
		cmd.setRoleIds(List.of(99L));
		assertThatThrownBy(() -> as(TENANT_B, () -> {
			this.userCommandService.bindRoles(userA, cmd);
			return null;
		})).isInstanceOf(ServiceException.class);
		assertThat(this.jdbcTemplate.queryForList(
			"select role_id from lx_sys_user_role where user_id = ?", Long.class, userA)).isEmpty();
	}

	@Test
	@DisplayName("分页只看本租户；删除后用户名可复用")
	void pageShouldStayInTenantAndDeleteShouldFreeUsername() {
		long userA = as(TENANT_A, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!")));
		as(TENANT_B, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!")));
		as(TENANT_A, () -> this.userCommandService.create(userCmd("bob", "Passw0rd!")));

		assertThat(as(TENANT_A, () -> this.userQueryService.page(new UserPageQuery()).total())).isEqualTo(2L);
		assertThat(as(TENANT_B, () -> this.userQueryService.page(new UserPageQuery()).total())).isEqualTo(1L);

		as(TENANT_A, () -> {
			this.userCommandService.delete(userA);
			return null;
		});
		assertThatThrownBy(() -> as(TENANT_A, () -> this.userQueryService.detail(userA)))
			.isInstanceOf(ServiceException.class);

		long recreated = as(TENANT_A, () -> this.userCommandService.create(userCmd("alice", "Passw0rd!")));
		assertThat(recreated).isNotEqualTo(userA);
	}

	private long tenantVersion(long tenantId) {
		return this.jdbcTemplate.queryForObject(
			"select session_version from lx_sys_tenant where id = ?", Long.class, tenantId);
	}

	private void ensureTenant(long id, String code) {
		this.jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name) values (?, ?, ?) "
			+ "on conflict (id) do nothing", id, code, code);
	}
}
