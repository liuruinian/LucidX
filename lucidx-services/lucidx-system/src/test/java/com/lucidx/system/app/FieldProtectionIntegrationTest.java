package com.lucidx.system.app;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.security.jwt.LxJwtAuthenticationConverter;
import com.lucidx.common.security.property.LxSecurityProperties;
import com.lucidx.common.security.tenant.ClaimBasedTenantResolver;
import com.lucidx.common.security.tenant.TenantContextFilter;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.common.web.exception.GlobalExceptionHandler;
import com.lucidx.common.web.jackson.FieldProtectionModule;
import com.lucidx.system.adapter.web.UserController;
import com.lucidx.system.app.dto.RoleCreateCmd;
import com.lucidx.system.app.dto.RoleUpdateCmd;
import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.service.FieldPolicyQueryService;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.service.TenantResourceService;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.service.UserExportService;
import com.lucidx.system.app.service.UserFieldService;
import com.lucidx.system.app.service.UserQueryService;
import com.lucidx.system.domain.model.entity.UserFields;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * 隔离 PG、签名 JWT、真实权限转换、租户过滤和方法安全；断言原始 JSON / CSV，而非前端展示。
 */
@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
@Import(FieldProtectionIntegrationTest.Controllers.class)
class FieldProtectionIntegrationTest extends AbstractPersistenceIntegrationTest {
	private static final long TENANT = 9851, OTHER = 9852;
	private static final LxTenant CONTEXT_A = LxTenant.of(TENANT, "field-a", IsolationMode.ROW, 0);
	private static final String EMAIL = "private@example.org", MOBILE = "13800001234";
	private static final RSAKey KEY = key();
	private final JsonMapper mapper = JsonMapper.builder()
		.addModule(new FieldProtectionModule()).build();
	private final UserCommandService commands;
	private final UserQueryService queries;
	private final RoleCommandService roles;
	private final PermissionQueryService permissions;
	private final FieldPolicyQueryService policies;
	private final TenantResourceService pools;
	private final UserController controller;
	private final FieldGuard guard;

	@Autowired
	FieldProtectionIntegrationTest(
		JdbcTemplate jdbcTemplate,
		UserCommandService commands,
		UserQueryService queries,
		RoleCommandService roles,
		PermissionQueryService permissions,
		FieldPolicyQueryService policies,
		TenantResourceService pools,
		UserController controller,
		FieldGuard guard
	) {
		super(jdbcTemplate);
		this.commands = commands;
		this.queries = queries;
		this.roles = roles;
		this.permissions = permissions;
		this.policies = policies;
		this.pools = pools;
		this.controller = controller;
		this.guard = guard;
	}
	private MockMvc mvc;
	private long actor, target, foreign, role;

	private static UserCreateCmd user(String name) {
		UserCreateCmd cmd = new UserCreateCmd();
		cmd.setUsername(name);
		cmd.setPassword("OnlyTest_38!");
		return cmd;
	}

	private static RSAKey key() {
		try {
			return new RSAKeyGenerator(2048).generate();
		}
		catch (Exception ex) {
			throw new ExceptionInInitializerError(ex);
		}
	}

	@BeforeEach
	void setup() {
		this.jdbcTemplate.execute("""
			truncate lx_sys_role_scope_organization,lx_sys_role_scope_department,lx_sys_user_role,\
			lx_sys_role_resource,lx_sys_role,lx_sys_user_department,lx_sys_user_post,lx_sys_user\
			""");
		for (long id : List.of(TENANT, OTHER)) {
			this.jdbcTemplate.update("""
				insert into lx_sys_tenant(id,tenant_code,tenant_name,tenant_type) values(?,?,?,\
				'ENTERPRISE') on conflict(id) do update set status='ACTIVE',session_version=0\
				""", id, id == TENANT ? "field-a" : "field-b", "字段测试租户");
		}
		this.actor = as(CONTEXT_A, () -> this.commands.create(user("field-actor")));
		this.target = as(CONTEXT_A, () -> this.commands.create(user("field-target")));
		this.foreign = as(LxTenant.of(OTHER, "field-b", IsolationMode.ROW, 0),
				() -> this.commands.create(user("field-other")));
		this.jdbcTemplate.update("update lx_sys_user set email=?,mobile=? where id in (?,?)", EMAIL,
				MOBILE, this.target, this.foreign);
		this.pools.grant(TENANT, List.of(1200L));
		this.role = newRole("FIELD_READER", List.of(UserFields.READ, UserFields.UPDATE,
				UserFields.CREATE, UserFields.EXPORT));
		bind(List.of(this.role));
		LxSecurityProperties properties = new LxSecurityProperties();
		this.mvc = MockMvcBuilders.standaloneSetup(this.controller).setControllerAdvice(new GlobalExceptionHandler())
			.setMessageConverters(new ByteArrayHttpMessageConverter(),
				new JacksonJsonHttpMessageConverter(this.mapper))
			.addFilters(new TenantContextFilter(new ClaimBasedTenantResolver(properties), properties)).build();
	}

	@AfterEach
	void cleanup() {
		SecurityContextHolder.clearContext();
		TenantContextHolder.clear();
	}

	@Test
	void noOperationPermissionCannotReadWriteOrExportEvenWithFieldGrant() {
		grant(List.of(UserFields.EMAIL.rawPermission(), UserFields.EMAIL.writePermission()));
		assertThat(http(get("/system/user/" + this.target)).getResponse().getStatus()).isEqualTo(403);
		assertThat(update("\"email\":null").getResponse().getStatus()).isEqualTo(403);
		assertThat(http(get("/system/user/export")).getResponse().getStatus()).isEqualTo(403);
		assertThat(database("email")).isEqualTo(EMAIL);
	}

	@Test
	void defaultHidesFieldsInRawListAndDetailResponses() {
		MvcResult detail = http(get("/system/user/" + this.target));
		assertThat(detail.getResponse().getStatus()).isEqualTo(200);
		assertThat(json(detail).path("data").has("email")).isFalse();
		assertThat(json(detail).path("data").has("mobile")).isFalse();
		assertThat(json(detail).path("data").path("fieldAccess").path("email").path("read").asString())
				.isEqualTo("HIDDEN");
		assertThat(body(http(get("/system/user/page")))).doesNotContain(EMAIL, MOBILE);
	}

	@Test
	void maskedReadAndExportUseTheSameProjection() {
		grant(List.of(UserFields.READ, UserFields.EXPORT, UserFields.EMAIL.maskedPermission(),
				UserFields.MOBILE.maskedPermission()));
		String detail = body(http(get("/system/user/" + this.target)));
		assertThat(detail).contains("p***@***", "138****1234").doesNotContain(EMAIL, MOBILE);
		MvcResult export = http(get("/system/user/export"));
		assertThat(export.getResponse().getStatus()).isEqualTo(200);
		assertThat(export.getResponse().getContentType()).startsWith("text/csv");
		assertThat(body(export)).contains("p***@***", "138****1234").doesNotContain(EMAIL, MOBILE);
	}

	@Test
	void rawReadDoesNotImplicitlyAllowWritesOrNullClear() {
		grant(List.of(UserFields.READ, UserFields.UPDATE, UserFields.EMAIL.rawPermission(),
				UserFields.MOBILE.rawPermission()));
		assertThat(body(http(get("/system/user/" + this.target)))).contains(EMAIL, MOBILE);
		MvcResult write = update("\"email\":\"changed@example.org\",\"nickname\":\"不应写入\"");
		assertThat(write.getResponse().getStatus()).isEqualTo(403);
		assertThat(body(write)).doesNotContain("changed@example.org");
		assertThat(update("\"email\":null").getResponse().getStatus()).isEqualTo(403);
		assertThat(database("email")).isEqualTo(EMAIL);
		assertThat(database("nickname")).isNull();
	}

	@Test
	void unrelatedRoleCannotCombineFieldWriteWithAnotherRolesOperation() {
		grant(List.of(UserFields.READ, UserFields.UPDATE));
		long unrelated = newRole("FIELD_UNRELATED", List.of(UserFields.READ, UserFields.EMAIL.writePermission()));
		bind(List.of(this.role, unrelated));
		assertThat(update("\"email\":\"changed@example.org\"").getResponse().getStatus()).isEqualTo(403);
		assertThat(database("email")).isEqualTo(EMAIL);
	}

	@Test
	void explicitWriteAllowsClearButOmissionPreservesOtherProtectedField() {
		grant(List.of(UserFields.READ, UserFields.UPDATE, UserFields.EMAIL.writePermission()));
		assertThat(json(update("\"email\":null,\"nickname\":\"改名\"")).path("code").asInt()).isZero();
		assertThat(database("email")).isNull();
		assertThat(database("mobile")).isEqualTo(MOBILE);
		assertThat(database("nickname")).isEqualTo("改名");
	}

	@Test
	void omissionIsNotAnImplicitNullWriteEvenWithoutFieldPermission() {
		assertThat(json(update("\"nickname\":\"基本资料\"")).path("code").asInt()).isZero();
		assertThat(database("email")).isEqualTo(EMAIL);
		assertThat(database("mobile")).isEqualTo(MOBILE);
	}

	@Test
	void spoofedMetadataAndPresenceFlagsCannotBypassWriteGuard() {
		MvcResult forgedPresence = update("\"email\":\"changed@example.org\",\"emailProvided\":false");
		assertThat(forgedPresence.getResponse().getStatus()).isEqualTo(400);
		assertThat(json(forgedPresence).path("code").asInt()).isEqualTo(1001);
		assertThat(
				update(
				"\"fieldAccess\":{\"email\":{\"read\":\"RAW\",\"writable\":true}},\"email\":\"changed@example.org\"")
				.getResponse().getStatus()).isEqualTo(400);
		assertThat(database("email")).isEqualTo(EMAIL);
	}

	@Test
	void createAlsoRequiresExplicitFieldWritePermission() {
		String request = "{\"username\":\"field-new\",\"password\":\"OnlyTest_38!\",\"email\":\"new@example.org\"}";
		assertThat(http(post("/system/user").contentType("application/json").content(request))
				.getResponse().getStatus()).isEqualTo(403);
		grant(List.of(UserFields.READ, UserFields.CREATE, UserFields.EMAIL.writePermission()));
		MvcResult created = http(post("/system/user").contentType("application/json").content(request));
		assertThat(json(created).path("code").asInt()).isZero();
		assertThat(this.jdbcTemplate.queryForObject("select email from lx_sys_user where username='field-new'",
				String.class)).isEqualTo("new@example.org");
	}

	@Test
	void exportDoesNotBorrowRawFieldRightsFromReadOnlyRole() {
		grant(List.of(UserFields.READ, UserFields.EMAIL.rawPermission(), UserFields.MOBILE.rawPermission()));
		long exporter = newRole("FIELD_EXPORTER", List.of(UserFields.EXPORT));
		bind(List.of(this.role, exporter));
		assertThat(body(http(get("/system/user/" + this.target)))).contains(EMAIL);
		assertThat(body(http(get("/system/user/export")))).doesNotContain(EMAIL, MOBILE, "邮箱", "手机号");
		assertThat(http(get("/system/user/export").param("columns", "email")).getResponse().getStatus()).isEqualTo(403);
		assertThat(json(http(get("/system/user/export").param("columns", "email;drop"))).path("code").asInt())
				.isEqualTo(1001);
	}

	@Test
	void rawExportIsExplicitAndFormulaSafeAndNeverCrossTenant() {
		grant(List.of(UserFields.EXPORT, UserFields.EMAIL.rawPermission(), UserFields.MOBILE.rawPermission()));
		this.jdbcTemplate.update("update lx_sys_user set nickname='=SUM(1,2)' where id=?", this.target);
		String csv = body(http(get("/system/user/export")));
		assertThat(csv).contains(EMAIL, MOBILE, "'=SUM(1,2)").doesNotContain("field-other");
	}

	@Test
	void oldTokenAndRevokedPoolNeverKeepFieldAccess() {
		grant(List.of(UserFields.READ, UserFields.EMAIL.rawPermission()));
		long old = version();
		grant(List.of(UserFields.READ));
		assertThat(json(http(get("/system/user/" + this.target), old)).path("code").asInt()).isEqualTo(1103);
		grant(List.of(UserFields.READ, UserFields.EMAIL.rawPermission()));
		this.pools.grant(TENANT, ids(List.of(UserFields.READ)));
		assertThat(body(http(get("/system/user/" + this.target)))).doesNotContain(EMAIL);
	}

	@Test
	void disabledRoleAndCrossTenantForgeryAreRejected() {
		long raw = newRole("FIELD_RAW", List.of(UserFields.READ, UserFields.EMAIL.rawPermission()));
		bind(List.of(this.role, raw));
		RoleUpdateCmd cmd = new RoleUpdateCmd();
		cmd.setId(raw);
		cmd.setRoleName("原文角色");
		cmd.setDataScope("SELF");
		cmd.setStatus("DISABLED");
		as(CONTEXT_A, () -> {
			this.roles.update(cmd);
			return null;
		});
		assertThat(body(http(get("/system/user/" + this.target)))).doesNotContain(EMAIL);
		assertThat(json(http(get("/system/user/" + this.foreign))).path("code").asInt()).isEqualTo(1002);
		assertThatThrownBy(() -> this.policies.snapshot(OTHER, this.actor, 0, UserFields.READ))
				.isInstanceOf(ServiceException.class);
	}

	@Test
	void dtoStringsAndAsyncProjectionDoNotCarryRawValues() {
		UserCreateCmd cmd = new UserCreateCmd();
		cmd.setUsername("safe");
		cmd.setPassword("never-log-this");
		cmd.setEmail(EMAIL);
		cmd.setMobile(MOBILE);
		assertThat(cmd.toString()).doesNotContain(EMAIL, MOBILE, "never-log-this");
		assertThat(this.guard.projectAtExecution(Map.of("id", this.target, "email", EMAIL, "mobile", MOBILE),
				UserFields.DEFINITIONS, UserFields.READ))
			.doesNotContainKeys("email", "mobile");
	}

	@Test
	void credentialStyleTokenWithNoUserRolesDoesNotGetFieldAccess() {
		grant(List.of(UserFields.READ, UserFields.UPDATE, UserFields.EMAIL.rawPermission(),
				UserFields.EMAIL.writePermission()));
		authenticate(version(), false);
		try {
			assertThat(body(this.mvc.perform(get("/system/user/" + this.target)).andReturn())).doesNotContain(EMAIL);
			assertThat(this.mvc.perform(put("/system/user").contentType("application/json")
					.content("{\"id\":\"" + this.target + "\",\"email\":null}")).andReturn().getResponse().getStatus())
					.isEqualTo(403);
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
		finally {
			cleanup();
		}
	}

	@Test
	void exportLimitIsExplicitAndNeverSilentlyTruncatesRows() {
		this.jdbcTemplate.update("insert into lx_sys_user(id,tenant_id,username,password_hash) "
			+ "select 700000+g,?,'limit-user-'||g,'test-only-hash' from generate_series(1,1000) g", TENANT);
		MvcResult rejected = http(get("/system/user/export"));
		assertThat(json(rejected).path("code").asInt()).isEqualTo(1004);
		assertThat(body(rejected)).contains("1000").doesNotContain("limit-user-");
		this.jdbcTemplate.update("delete from lx_sys_user where username in('limit-user-999','limit-user-1000')");
		MvcResult allowed = http(get("/system/user/export"));
		assertThat(allowed.getResponse().getContentType()).startsWith("text/csv");
		assertThat(body(allowed).lines().count()).isEqualTo(1001);
	}

	@Test
	void realMybatisTraceDoesNotLogRawProtectedRows() {
		grant(List.of(UserFields.READ, UserFields.EMAIL.rawPermission(), UserFields.MOBILE.rawPermission()));
		Logger logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory
				.getLogger("com.lucidx.system.infrastructure.mapper.UserMapper");
		Level old = logger.getLevel();
		ListAppender<ILoggingEvent> appender =
				new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
		appender.start();
		logger.setLevel(ch.qos.logback.classic.Level.TRACE);
		logger.addAppender(appender);
		try {
			assertThat(body(http(get("/system/user/" + this.target)))).contains(EMAIL, MOBILE);
			String logs = appender.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
					.collect(java.util.stream.Collectors.joining("\n"));
			assertThat(logs).contains("已隐藏").doesNotContain(EMAIL, MOBILE);
		}
		finally {
			logger.detachAppender(appender);
			logger.setLevel(old);
			appender.stop();
		}
	}

	private MvcResult update(String fields) {
		return http(put("/system/user").contentType("application/json")
				.content("{\"id\":\"" + this.target + "\",\"status\":\"ACTIVE\"," + fields + "}"));
	}

	private String database(String column) {
		return this.jdbcTemplate.queryForObject("select " + column + " from lx_sys_user where id=?",
				String.class, this.target);
	}

	private void grant(List<String> grants) {
		as(CONTEXT_A, () -> this.roles.assignResources(this.role, ids(grants)));
	}

	private long newRole(String code, List<String> grants) {
		RoleCreateCmd cmd = new RoleCreateCmd();
		cmd.setRoleCode(code);
		cmd.setRoleName(code);
		long id = as(CONTEXT_A, () -> this.roles.create(cmd));
		as(CONTEXT_A, () -> this.roles.assignResources(id, ids(grants)));
		return id;
	}

	private List<Long> ids(List<String> grants) {
		return grants.stream().flatMap(perm -> this.jdbcTemplate
				.queryForList("select id from lx_sys_resource where perms=? and resource_type in('BUTTON','API')",
				Long.class, perm).stream()).distinct().toList();
	}

	private void bind(List<Long> ids) {
		as(CONTEXT_A, () -> {
			UserRoleCmd cmd = new UserRoleCmd();
			cmd.setRoleIds(ids);
			this.commands.bindRoles(this.actor, cmd);
			return null;
		});
	}

	private long version() {
		return this.jdbcTemplate.queryForObject("select session_version from lx_sys_tenant where id=?",
				Long.class, TENANT);
	}

	private <T> T as(LxTenant tenant, Supplier<T> call) {
		return TenantContextHolder.callWith(tenant, call);
	}

	private MvcResult http(RequestBuilder request) {
		return http(request, version());
	}

	private MvcResult http(RequestBuilder request, long version) {
		authenticate(version, true);
		try {
			return this.mvc.perform(request).andReturn();
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
		finally {
			cleanup();
		}
	}

	private String body(MvcResult result) {
		try {
			return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private tools.jackson.databind.JsonNode json(MvcResult result) {
		try {
			return this.mapper.readTree(body(result));
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	private void authenticate(long version, boolean userRoles) {
		try {
			PermissionSnapshotDTO snapshot = this.permissions.snapshot(TENANT, this.actor);
			JWTClaimsSet claims = new JWTClaimsSet.Builder().subject(String.valueOf(this.actor))
					.issueTime(Date.from(Instant.now())).expirationTime(Date.from(Instant.now().plusSeconds(120)))
				.claim("tenant_id", TENANT).claim("tenant_code", "field-a").claim("tsv", version).claim("permissions",
					snapshot.permissions()).claim("roles", userRoles ? snapshot.roles() : List.of()).build();
			SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
			jwt.sign(new RSASSASigner(KEY));
			Jwt decoded = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build().decode(jwt.serialize());
			SecurityContextHolder.getContext().setAuthentication(new LxJwtAuthenticationConverter(
					new LxSecurityProperties()).convert(decoded));
		}
		catch (Exception ex) {
			throw new IllegalStateException(ex);
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	@EnableMethodSecurity
	static class Controllers {
		@Bean
		UserController fieldUserController(UserCommandService commands, UserQueryService queries,
				UserFieldService fields,
				UserExportService exports,
				com.lucidx.system.app.service.OidcBindingService oidcBindings) {
			return new UserController(commands, queries, fields, exports, oidcBindings);
		}
	}
}
