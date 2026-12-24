package com.lucidx.system.app;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.ApiKeyAuthorizeCmd;
import com.lucidx.system.app.dto.ApiKeyBindCmd;
import com.lucidx.system.app.dto.ApiKeyCreateCmd;
import com.lucidx.system.app.dto.ApiKeyPageQuery;
import com.lucidx.system.app.dto.ApiKeyStatusCmd;
import com.lucidx.system.app.dto.ApiKeyUpdateCmd;
import com.lucidx.system.app.dto.OpenApiRouteCreateCmd;
import com.lucidx.system.app.dto.OpenApiRoutePageQuery;
import com.lucidx.system.app.dto.OpenApiRouteSyncCmd;
import com.lucidx.system.app.dto.OpenApiRouteUpdateCmd;
import com.lucidx.system.app.dto.UserUpdateCmd;
import com.lucidx.system.app.service.ApiKeyCommandService;
import com.lucidx.system.app.service.ApiKeyQueryService;
import com.lucidx.system.app.service.ApiKeyReconciler;
import com.lucidx.system.app.service.ApiKeySyncService;
import com.lucidx.system.app.service.OpenApiRouteService;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.vo.ApiKeySecretVO;
import com.lucidx.system.app.vo.ApiKeySyncResultVO;
import com.lucidx.system.app.vo.ApiKeyVO;
import com.lucidx.system.app.vo.OpenApiRouteSyncResultVO;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.ApisixAdminPort;
import com.lucidx.system.domain.gateway.OpenApiRouteGateway;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.entity.OpenApiRoute;
import com.lucidx.system.domain.model.value.UpstreamNode;
import com.lucidx.system.support.ApisixAdminStub;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

@org.springframework.context.annotation.Import(PolicySnapshotIntegrationTest.SqlMeasurement.class)
@DisplayName("API-Key 端到端（真实 PG + APISIX Admin Stub）")
class ApiKeyServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final LxTenant TENANT_A = LxTenant.of(9001L, "tenant-a", IsolationMode.ROW, 0L);
	private static final LxTenant TENANT_B = LxTenant.of(9002L, "tenant-b", IsolationMode.ROW, 0L);
	private static final long USER_A = 9101L;
	private static final long USER_B = 9102L;
	private static final String MASTER_KEY = temporaryKey();
	private static final ApisixAdminStub APISIX = ApisixAdminStub.start();
	private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

	private final ApiKeyCommandService commandService;
	private final ApiKeyQueryService queryService;
	private final OpenApiRouteService routeService;
	private final ApiKeySyncService syncService;
	private final ApiKeyBindGateway bindGateway;
	private final OpenApiRouteGateway routeGateway;
	private final UserCommandService userCommandService;

	@DynamicPropertySource
	static void apisixProperties(DynamicPropertyRegistry registry) {
		registry.add("lucidx.apikey.apisix-admin-url", APISIX::url);
		registry.add("lucidx.apikey.apisix-admin-key", () -> "test-admin-key");
		registry.add("lucidx.apikey.master-key", () -> MASTER_KEY);
		registry.add("lucidx.apikey.reconcile-enabled", () -> "false");
	}

	@AfterAll
	static void stopStub() {
		APISIX.close();
	}

	@BeforeEach
	void resetData() {
		this.jdbcTemplate.execute("truncate table apisix_ak_custom_routes, apisix_openapi_routes, "
			+ "apisix_ak_custom_binds");
		this.jdbcTemplate.update("delete from lx_sys_user where tenant_id in (?, ?)", 9001L, 9002L);
		this.jdbcTemplate.update("delete from lx_sys_tenant where id in (?, ?)", 9001L, 9002L);
		this.jdbcTemplate
				.update("insert into lx_sys_tenant(id, tenant_code, tenant_name) values (9001, 'tenant-a', '租户A')");
		this.jdbcTemplate
				.update("insert into lx_sys_tenant(id, tenant_code, tenant_name) values (9002, 'tenant-b', '租户B')");
		this.jdbcTemplate.update("insert into lx_sys_user(id, tenant_id, username, password_hash, nickname, status) "
			+ "values (9101, 9001, 'alice', '$2a$10$abcdefghijklmnopqrstuv', 'Alice', 'ACTIVE')");
		this.jdbcTemplate.update("insert into lx_sys_user(id, tenant_id, username, password_hash, nickname, status) "
			+ "values (9102, 9002, 'bob', '$2a$10$abcdefghijklmnopqrstuv', 'Bob', 'ACTIVE')");
		APISIX.clear();
	}

	private final ApiKeyReconciler reconciler;

	private final PolicySnapshotIntegrationTest.Statements statements;

	@Autowired
	ApiKeyServiceIntegrationTest(
		JdbcTemplate jdbcTemplate,
		ApiKeyCommandService commandService,
		ApiKeyQueryService queryService,
		OpenApiRouteService routeService,
		ApiKeySyncService syncService,
		ApiKeyBindGateway bindGateway,
		OpenApiRouteGateway routeGateway,
		UserCommandService userCommandService,
		ApiKeyReconciler reconciler,
		PolicySnapshotIntegrationTest.Statements statements
	) {
		super(jdbcTemplate);
		this.commandService = commandService;
		this.queryService = queryService;
		this.routeService = routeService;
		this.syncService = syncService;
		this.bindGateway = bindGateway;
		this.routeGateway = routeGateway;
		this.userCommandService = userCommandService;
		this.reconciler = reconciler;
		this.statements = statements;
	}

	@Test
	void staleEditVersionCannotOverwriteNewerCustomerProfile() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			long id = this.commandService.create(createCmd("StaleEdit")).getId();
			ApiKeyVO loaded = this.queryService.detail(id);
			ApiKeyUpdateCmd first = updateCmd(id, "窗口一", loaded.getVersion());
			this.commandService.update(first);
			ApiKeyUpdateCmd stale = updateCmd(id, "过时窗口", loaded.getVersion());
			assertThatThrownBy(() -> this.commandService.update(stale))
				.isInstanceOf(ServiceException.class).hasMessageContaining("其他操作修改");
			assertThat(this.queryService.detail(id).getCustomerName()).isEqualTo("窗口一");
		});
	}

	@Test
	void keyAndRoutePagesHonorWhitelistedSorting() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			this.commandService.create(createCmd("ALPHA"));
			this.commandService.create(createCmd("ZULU"));
			ApiKeyPageQuery keys = new ApiKeyPageQuery();
			keys.setOrderBy("customer_code");
			keys.setOrderDirection("ASC");
			assertThat(this.queryService.page(keys).records())
				.extracting(ApiKeyVO::getCustomerCode)
				.containsExactly("ALPHA", "ZULU");

			this.routeService.create(routeCmd("alpha_route"));
			this.routeService.create(routeCmd("zulu_route"));
			OpenApiRoutePageQuery routes = new OpenApiRoutePageQuery();
			routes.setOrderBy("route_key");
			routes.setOrderDirection("ASC");
			assertThat(this.routeService.page(routes).records())
				.extracting(com.lucidx.system.app.vo.OpenApiRouteVO::getRouteKey)
				.containsExactly("alpha_route", "zulu_route");
		});
	}

	@Test
	void authorizationReadCommitsFailClosedAudit() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			long id = this.commandService.create(createCmd("AUTHORIZATION_AUDIT")).getId();
			assertThat(this.queryService.authorization(id).getBindId()).isEqualTo(id);
		});

		assertThat(this.jdbcTemplate.queryForObject("""
			select count(*) from lx_sys_audit_outbox
			where event_json->>'operation' = 'system:apikey:authorization'
			and event_json->>'outcome' = 'SUCCESS'
			""", Long.class)).isOne();
	}

	@Test
	void staleOperationalCommandsCannotOverwriteApiKeyOrRouteState() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			long id = this.commandService.create(createCmd("StaleOperations")).getId();
			long version = this.queryService.detail(id).getVersion();
			ApiKeyBindCmd bind = new ApiKeyBindCmd();
			bind.setUserId(USER_A);
			bind.setExpectedVersion(version);
			this.commandService.bind(id, bind);
			ApiKeyStatusCmd status = new ApiKeyStatusCmd();
			status.setStatus(0);
			status.setExpectedVersion(version);
			assertThatThrownBy(() -> this.commandService.changeStatus(id, status))
				.isInstanceOf(ServiceException.class).hasMessageContaining("其他操作修改");
			ApiKeyAuthorizeCmd authorize = new ApiKeyAuthorizeCmd();
			authorize.setRouteIds(List.of());
			authorize.setExpectedVersion(version);
			assertThatThrownBy(() -> this.commandService.saveRoutes(id, authorize))
				.isInstanceOf(ServiceException.class).hasMessageContaining("其他操作修改");
		});
		TenantContextHolder.runWith(TENANT_A, () -> {
			long routeId = this.routeService.create(routeCmd("stale_route"));
			OpenApiRouteUpdateCmd update = new OpenApiRouteUpdateCmd();
			update.setId(routeId);
			update.setRouteKey("stale_route");
			update.setRouteName("新名称");
			update.setHttpMethod("GET");
			update.setUri("/stale");
			update.setUpstreamNodes(List.of(new UpstreamNode("demo-app", 5678, 1)));
			update.setExpectedVersion(0L);
			this.routeService.update(update);
			update.setRouteName("旧窗口");
			update.setExpectedVersion(0L);
			assertThatThrownBy(() -> this.routeService.update(update))
				.isInstanceOf(ServiceException.class).hasMessageContaining("其他操作修改");
			assertThatThrownBy(() -> this.routeService.delete(routeId, 0L))
				.isInstanceOf(ServiceException.class).hasMessageContaining("其他操作修改");
		});
	}

	private static ApiKeyUpdateCmd updateCmd(long id, String name, long version) {
		ApiKeyUpdateCmd cmd = new ApiKeyUpdateCmd();
		cmd.setId(id);
		cmd.setCustomerName(name);
		cmd.setExpectedVersion(version);
		return cmd;
	}

	@Test
	void listingUserAndRouteInformationUsesAConstantNumberOfReads() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			long route = this.routeService.create(routeCmd("paged"));
			for (int index = 0; index < 5; index++) {
				long id = this.commandService.create(createCmd("Paged" + index)).getId();
				ApiKeyBindCmd bind = new ApiKeyBindCmd();
				bind.setUserId(USER_A);
				this.commandService.bind(id, bind);
				this.bindGateway.replaceAuthorizedRoutes(id, List.of(route));
			}
			int count = this.statements.count(() -> {
				PageResult<ApiKeyVO> page = this.queryService.page(new ApiKeyPageQuery());
				assertThat(page.total()).isEqualTo(5);
				assertThat(page.records()).hasSize(5).allSatisfy(row -> {
					assertThat(row.getBindUsername()).isEqualTo("alice");
					assertThat(row.getBindNickname()).isEqualTo("Alice");
					assertThat(row.getAuthorizedRouteCount()).isOne();
					assertThat(row.getCustomerCode()).startsWith("Paged");
					assertThat(row.getTenantId()).isEqualTo(TENANT_A.tenantId());
				});
			});
			assertThat(count).isLessThanOrEqualTo(2);
		});
		TenantContextHolder.runWith(TENANT_B, () ->
			assertThat(this.queryService.page(new ApiKeyPageQuery()).records()).isEmpty());
	}

	@Test
	void associationStorageRejectsCrossTenantReadsWritesAndDeletion() {
		long id = TenantContextHolder.callWith(TENANT_A,
			() -> this.commandService.create(createCmd("TenantIsolation")).getId());
		long route = this.routeService.create(routeCmd("scoped"));
		TenantContextHolder.runWith(TENANT_A, () ->
			this.bindGateway.replaceAuthorizedRoutes(id, List.of(route, route)));
		TenantContextHolder.runWith(TENANT_B, () -> {
			assertThatThrownBy(() -> this.bindGateway.findAuthorizedRouteIds(id))
				.isInstanceOf(ServiceException.class);
			assertThatThrownBy(() -> this.bindGateway.replaceAuthorizedRoutes(id, List.of()))
				.isInstanceOf(ServiceException.class);
			assertThatThrownBy(() -> this.bindGateway.deleteAuthorizedRoutes(id))
				.isInstanceOf(ServiceException.class);
		});
		TenantContextHolder.runWith(TENANT_A, () ->
			assertThat(this.bindGateway.findAuthorizedRouteIds(id)).containsExactly(route));
	}

	@Test
	void failedPreflightCreatesNeitherBindingNorCredential() {
		APISIX.respond(503, "unavailable");
		TenantContextHolder.runWith(TENANT_A, () -> {
			assertThatThrownBy(() -> this.commandService.create(createCmd("Unavailable")))
				.isInstanceOf(ServiceException.class);
			assertThat(this.queryService.page(new ApiKeyPageQuery()).total()).isZero();
		});
		assertThat(APISIX.requests()).hasSize(1);
	}

	@Test
	void revocationDuringDeliveryIsRecheckedBeforeAcknowledgement() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			long id = this.commandService.create(createCmd("Recheck")).getId();
			ApiKeyBindCmd bind = new ApiKeyBindCmd();
			bind.setUserId(USER_A);
			this.commandService.bind(id, bind);
			Long route = this.routeService.create(routeCmd("recheck"));
			this.bindGateway.replaceAuthorizedRoutes(id, List.of(route));
			APISIX.clear();
			AtomicBoolean once = new java.util.concurrent.atomic.AtomicBoolean();
			doAnswer(call -> {
				if (once.compareAndSet(false, true)) {
					this.jdbcTemplate.update("update lx_sys_user set status = 'DISABLED' where id = ?", USER_A);
					this.syncService.resyncByUser(USER_A);
				}
				return call.callRealMethod();
			}).when(this.admin).upsertConsumer(anyString(), anyMap());
			this.commandService.sync(id);
			assertThat(APISIX.requests()).hasSize(2);
			assertThat(APISIX.requests().getLast().body()).contains("__none__").doesNotContain("recheck");
			assertThat(this.bindGateway.findById(id).orElseThrow().getSyncStatus()).isEqualTo("SYNCED");
		});
	}

	@MockitoSpyBean
	private ApisixAdminPort admin;

	@Test
	void mutationsAndReconciliationNeverCallTheAdminApiInADatabaseTransaction() {
		List<Boolean> transactions = new ArrayList<Boolean>();
		org.mockito.stubbing.Answer<Object> recordTransaction = call -> {
			transactions.add(TransactionSynchronizationManager.isActualTransactionActive());
			return call.callRealMethod();
		};
		doAnswer(recordTransaction).when(this.admin).preflight();
		doAnswer(recordTransaction).when(this.admin).upsertConsumer(anyString(), anyMap());
		doAnswer(recordTransaction).when(this.admin).upsertCredential(anyString(), anyString());
		doAnswer(recordTransaction).when(this.admin).deleteCredential(anyString());
		doAnswer(recordTransaction).when(this.admin).deleteConsumer(anyString());
		doAnswer(recordTransaction).when(this.admin).disableRoute(anyString());
		TenantContextHolder.runWith(TENANT_A, () -> {
			ApiKeySecretVO secret = this.commandService.create(createCmd("NoTx"));
			long id = secret.getId();
			ApiKeyBindCmd cmd = new ApiKeyBindCmd();
			cmd.setUserId(USER_A);
			this.commandService.bind(id, cmd);
			this.commandService.rotateSecret(id);
			this.commandService.unbind(id);
			this.commandService.sync(id);
			this.jdbcTemplate.update("update apisix_ak_custom_binds set last_sync_at = now() - interval '1 hour'");
			assertThat(this.reconciler.runBatch()).isOne();
			this.commandService.delete(id);
			this.routeService.delete(this.routeService.create(routeCmd("no_tx")));
		});
		assertThat(transactions).hasSizeGreaterThan(9).containsOnly(false);
	}

	@Test
	void failedCredentialRotationKeepsEncryptedDesiredStateAndRetriesTheCredential() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			ApiKeySecretVO secret = this.commandService.create(createCmd("RetryRotate"));
			long id = secret.getId();
			APISIX.respond(503, "private-detail");
			assertThatThrownBy(() -> this.commandService.rotateSecret(id))
				.isInstanceOf(ServiceException.class).hasMessageNotContaining("private-detail");
			ApiKeyBind pending = this.bindGateway.findById(id).orElseThrow();
			assertThat(pending.getSyncStatus()).isEqualTo("FAILED");
			assertThat(pending.getSyncMessage()).doesNotContain("private-detail");
			APISIX.clear();
			this.jdbcTemplate.update("update apisix_ak_custom_binds set last_sync_at = now() - interval '1 hour'");
			assertThat(this.reconciler.runBatch()).isOne();
			assertThat(this.bindGateway.findById(id).orElseThrow().getSyncStatus()).isEqualTo("SYNCED");
			assertThat(APISIX.requests()).anySatisfy(request -> {
				assertThat(request.path()).contains("/credentials/");
				assertThat(request.body()).doesNotContain(secret.getSecret());
			});
		});
	}

	@Test
	void failedDeletionRetriesOnlyDeletionAndNeverRecreatesTheConsumer() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			long id = this.commandService.create(createCmd("RetryDelete")).getId();
			APISIX.respond(503, "private-detail");
			assertThatThrownBy(() -> this.commandService.delete(id)).isInstanceOf(ServiceException.class);
			ApiKeyBind pending = this.bindGateway.findById(id).orElseThrow();
			assertThat(pending.getSyncStatus()).isEqualTo("FAILED");
			assertThat(pending.enabled()).isFalse();
			APISIX.clear();
			assertThatThrownBy(() -> this.commandService.rotateSecret(id)).isInstanceOf(ServiceException.class);
			this.jdbcTemplate.update("update apisix_ak_custom_binds set last_sync_at = now() - interval '1 hour'");
			assertThat(this.reconciler.runBatch()).isOne();
			assertThat(this.bindGateway.findById(id)).isEmpty();
			assertThat(APISIX.requests()).hasSize(2).allSatisfy(request ->
				assertThat(request.method()).isEqualTo("DELETE"));
		});
	}

	@Test
	void oneTimeSecretsAreNotFormattedInApplicationLogs() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			ApiKeySecretVO secret = this.commandService.create(createCmd("NoLogs"));
			boolean exposed = secret.toString().contains(secret.getSecret());
			assertThat(exposed).isFalse();
		});
	}

	@Test
	void inFlightDeliveryPreventsRacingCommandsAndReconciliationUntilTheLeaseExpires() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			long id = this.commandService.create(createCmd("Racing")).getId();
			this.jdbcTemplate.update("""
				update apisix_ak_custom_binds
					set sync_owner = '00000000-0000-0000-0000-000000000001',
						sync_until = statement_timestamp() + interval '1 minute',
						last_sync_at = null
					where id = ?
				""", id);
			APISIX.clear();
			assertThatThrownBy(() -> this.commandService.rotateSecret(id)).isInstanceOf(ServiceException.class);
			assertThat(this.reconciler.runBatch()).isZero();
			assertThat(APISIX.requests()).isEmpty();
			this.jdbcTemplate.update("""
				update apisix_ak_custom_binds set sync_until = statement_timestamp() - interval '1 second'
				where id = ?
				""", id);
			assertThat(this.reconciler.runBatch()).isOne();
			assertThat(APISIX.requests()).hasSize(1);
		});
	}

	@Test
	void leaseLossDuringTheHttpCallCannotAcknowledgeAnotherWorkersDelivery() {
		TenantContextHolder.runWith(TENANT_A, () -> {
			long id = this.commandService.create(createCmd("Fencing")).getId();
			doAnswer(call -> {
				this.jdbcTemplate.update("""
					update apisix_ak_custom_binds
						set sync_owner = '00000000-0000-0000-0000-000000000002',
							sync_until = statement_timestamp() + interval '1 minute',
							sync_status = 'PENDING'
						where id = ?
					""", id);
				return call.callRealMethod();
			}).when(this.admin).upsertConsumer(anyString(), anyMap());
			assertThatThrownBy(() -> this.commandService.sync(id)).isInstanceOf(ServiceException.class);
			assertThat(this.bindGateway.findById(id).orElseThrow().getSyncStatus()).isEqualTo("PENDING");
			assertThat(this.reconciler.runBatch()).isZero();
		});
	}

	@Test
	void competingReconciliationJobsOnlySendStaleBindingsOncePerInterval() throws Exception {
		TenantContextHolder.runWith(TENANT_A, () -> this.commandService.create(createCmd("ReconcileA")));
		TenantContextHolder.runWith(TENANT_B, () -> this.commandService.create(createCmd("ReconcileB")));
		APISIX.clear();
		assertThat(this.reconciler.runBatch()).isZero();
		this.jdbcTemplate.update("update apisix_ak_custom_binds set last_sync_at = now() - interval '1 hour'");

		try (ExecutorService workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
			Future<Integer> first = workers.submit(this.reconciler::runBatch);
			Future<Integer> other = workers.submit(this.reconciler::runBatch);

			assertThat(first.get() + other.get()).isEqualTo(2);
		}
		assertThat(this.reconciler.runBatch()).isZero();
		assertThat(APISIX.requests()).hasSize(2);
		assertThat(TenantContextHolder.getOrNull()).isNull();
		assertThat(this.jdbcTemplate.queryForObject("""
			select count(*) from apisix_ak_custom_binds where sync_status = 'SYNCED'
			""", Integer.class)).isEqualTo(2);
	}

	@Test
	@DisplayName("新建 API-Key：密文落库、APISIX Consumer+凭证同步、跨租户不可见")
	void createShouldEncryptAndSyncConsumer() throws Exception {
		AtomicReference<ApiKeySecretVO> created = new AtomicReference<>();
		TenantContextHolder.runWith(TENANT_A, () -> created.set(this.commandService.create(createCmd("C001"))));
		ApiKeySecretVO secret = created.get();

		assertThat(secret.getAppKey()).startsWith("ak_");
		assertThat(secret.getSecret()).startsWith("sk_");
		String dbCipher = this.jdbcTemplate.queryForObject(
			"select secret_key from apisix_ak_custom_binds where id = ?", String.class, secret.getId());
		assertThat(dbCipher).startsWith("AK:v1:").doesNotContain(secret.getSecret());

		ApiKeyBind bind = TenantContextHolder.callWith(TENANT_A,
			() -> this.bindGateway.findById(secret.getId()).orElseThrow());
		assertThat(bind.getTenantId()).isEqualTo(9001L);
		assertThat(bind.getTenantCode()).isEqualTo("tenant-a");
		assertThat(bind.getBindStatus()).isZero();
		assertThat(bind.getStatus()).isEqualTo(1);

		ApisixAdminStub.RecordedRequest consumer = APISIX.lastExact("PUT", "/apisix/admin/consumers");
		assertThat(consumer).isNotNull();
		JsonNode consumerBody = OBJECT_MAPPER.readTree(consumer.body());
		assertThat(consumerBody.path("username").asString()).isEqualTo(secret.getAppKey());
		assertThat(consumerBody.path("labels").path("ak_routes").asString()).isEqualTo("__none__");

		ApisixAdminStub.RecordedRequest credential = APISIX.last("PUT",
			"/apisix/admin/consumers/" + secret.getAppKey() + "/credentials/lucidx-hmac-" + secret.getAppKey());
		assertThat(credential).isNotNull();
		assertThat(OBJECT_MAPPER.readTree(credential.body()).path("plugins").path("hmac-auth")
			.path("secret_key").asString()).isEqualTo(secret.getSecret());

		PageResult<ApiKeyVO> pageA = TenantContextHolder.callWith(TENANT_A,
			() -> this.queryService.page(new ApiKeyPageQuery()));
		assertThat(pageA.total()).isEqualTo(1L);
		assertThat(pageA.records().get(0).getTenantCode()).isEqualTo("tenant-a");
		assertThat(pageA.records().get(0).getTenantId()).isEqualTo(9001L);

		PageResult<ApiKeyVO> pageB = TenantContextHolder.callWith(TENANT_B,
			() -> this.queryService.page(new ApiKeyPageQuery()));
		assertThat(pageB.total()).isZero();
	}

	@Test
	@DisplayName("绑定 + 授权：消费者标签写入路由码；用户禁用事件后自动收紧为 __none__")
	void bindAuthorizeAndDisableUserShouldSyncLabels() throws Exception {
		AtomicReference<Long> bindId = new AtomicReference<>();
		Long routeId = TenantContextHolder.callWith(TENANT_A, () -> this.routeService.create(routeCmd("user_page")));
		ApiKeySecretVO secret = TenantContextHolder.callWith(TENANT_A,
			() -> this.commandService.create(createCmd("C002")));
		bindId.set(secret.getId());

		ApiKeyBindCmd bindCmd = new ApiKeyBindCmd();
		bindCmd.setUserId(USER_A);
		TenantContextHolder.runWith(TENANT_A, () -> this.commandService.bind(secret.getId(), bindCmd));
		JsonNode afterBind = OBJECT_MAPPER.readTree(APISIX.lastExact("PUT", "/apisix/admin/consumers").body());
		assertThat(afterBind.path("labels").path("ak_routes").asString()).isEqualTo("__none__");

		ApiKeyAuthorizeCmd authorizeCmd = new ApiKeyAuthorizeCmd();
		authorizeCmd.setRouteIds(List.of(routeId));
		ApiKeySyncResultVO syncResult = TenantContextHolder.callWith(TENANT_A,
			() -> this.commandService.saveRoutes(secret.getId(), authorizeCmd));
		assertThat(syncResult.getEffectiveRoutes()).containsExactly("user_page");
		JsonNode afterAuth = OBJECT_MAPPER.readTree(APISIX.lastExact("PUT", "/apisix/admin/consumers").body());
		assertThat(afterAuth.path("labels").path("ak_routes").asString()).isEqualTo("user_page");

		// 跨租户用户不能绑定
		ApiKeyBindCmd crossTenant = new ApiKeyBindCmd();
		crossTenant.setUserId(USER_B);
		TenantContextHolder.runWith(TENANT_A, () -> assertThatThrownBy(
			() -> this.commandService.bind(secret.getId(), crossTenant)).isInstanceOf(ServiceException.class));

		// 用户禁用 -> 事务提交后事件刷新消费者标签
		UserUpdateCmd userUpdate = new UserUpdateCmd();
		userUpdate.setId(USER_A);
		userUpdate.setNickname("Alice");
		userUpdate.setStatus("DISABLED");
		TenantContextHolder.runWith(TENANT_A, () -> this.userCommandService.update(userUpdate));

		JsonNode afterDisable = OBJECT_MAPPER.readTree(APISIX.lastExact("PUT", "/apisix/admin/consumers").body());
		assertThat(afterDisable.path("labels").path("ak_routes").asString()).isEqualTo("__none__");
		ApiKeyBind bind = TenantContextHolder.callWith(TENANT_A,
			() -> this.bindGateway.findById(secret.getId()).orElseThrow());
		List<String> effective = TenantContextHolder.callWith(TENANT_A,
			() -> this.syncService.effectiveRouteKeys(bind));
		assertThat(effective).isEmpty();
	}

	@Test
	@DisplayName("更新副本：同 AppKey 覆盖凭证 Secret，旧 Secret 不再被写入")
	void rotateSecretShouldOverwriteCredential() throws Exception {
		ApiKeySecretVO created = TenantContextHolder.callWith(TENANT_A,
			() -> this.commandService.create(createCmd("C003")));
		ApiKeySecretVO rotated = TenantContextHolder.callWith(TENANT_A,
			() -> this.commandService.rotateSecret(created.getId()));

		assertThat(rotated.getAppKey()).isEqualTo(created.getAppKey());
		assertThat(rotated.getSecret()).isNotEqualTo(created.getSecret());
		ApisixAdminStub.RecordedRequest credential = APISIX.last("PUT",
			"/apisix/admin/consumers/" + created.getAppKey() + "/credentials/lucidx-hmac-" + created.getAppKey());
		assertThat(credential).isNotNull();
		assertThat(OBJECT_MAPPER.readTree(credential.body()).path("plugins").path("hmac-auth")
			.path("secret_key").asString()).isEqualTo(rotated.getSecret());
	}

	@Test
	@DisplayName("删除 API-Key：清理 APISIX 凭证/Consumer 与授权关系并物理删除记录")
	void deleteShouldCleanupApisixAndRemoveRowPhysically() throws Exception {
		ApiKeySecretVO created = TenantContextHolder.callWith(TENANT_A,
			() -> this.commandService.create(createCmd("C004")));
		TenantContextHolder.runWith(TENANT_A, () -> this.commandService.delete(created.getId()));

		assertThat(APISIX.last("DELETE", "/apisix/admin/consumers/" + created.getAppKey()
			+ "/credentials/lucidx-hmac-" + created.getAppKey())).isNotNull();
		assertThat(APISIX.last("DELETE", "/apisix/admin/consumers/" + created.getAppKey())).isNotNull();
		Long remaining = this.jdbcTemplate.queryForObject(
			"select count(*) from apisix_ak_custom_binds where id = ?", Long.class, created.getId());
		assertThat(remaining).isZero();
		Long relations = this.jdbcTemplate.queryForObject(
			"select count(*) from apisix_ak_custom_routes where bind_id = ?", Long.class, created.getId());
		assertThat(relations).isZero();
		assertThat(TenantContextHolder.callWith(TENANT_A,
			() -> this.queryService.page(new ApiKeyPageQuery())).total()).isZero();
	}

	@Test
	@DisplayName("同步 API 路由：必须确认 ACL；路由带 hmac-auth/acl；停用路由同步 PATCH status=0")
	void syncRoutesShouldUpsertAclRouteAndDisable() throws Exception {
		TenantContextHolder.runWith(TENANT_A, () -> this.routeService.create(routeCmd("order_query")));
		OpenApiRouteSyncCmd unconfirmed = new OpenApiRouteSyncCmd();
		unconfirmed.setConfirmAcl(false);
		assertThatThrownBy(() -> this.routeService.sync(unconfirmed)).isInstanceOf(ServiceException.class);

		OpenApiRouteSyncCmd confirm = new OpenApiRouteSyncCmd();
		confirm.setConfirmAcl(true);
		confirm.setCleanup(true);
		OpenApiRouteSyncResultVO result = this.routeService.sync(confirm);
		assertThat(result.getCreatedCount()).isEqualTo(1);
		assertThat(result.getFailedCount()).isZero();

		ApisixAdminStub.RecordedRequest put = APISIX.last("PUT", "/apisix/admin/routes/lucidx_order_query");
		assertThat(put).isNotNull();
		JsonNode body = OBJECT_MAPPER.readTree(put.body());
		assertThat(body.path("plugins").has("hmac-auth")).isTrue();
		assertThat(body.path("plugins").path("acl").path("allow_labels").path("ak_routes").get(0).asString())
			.isEqualTo("order_query");

		Long routeId = TenantContextHolder.callWith(TENANT_A, () -> this.routeGateway.listActive().get(0).getId());
		// 通过领域状态切换验证停用同步
		OpenApiRoute route = this.routeGateway.findById(routeId).orElseThrow().changeStatus("DISABLED");
		this.routeGateway.update(route);
		APISIX.clear();
		OpenApiRouteSyncResultVO second = this.routeService.sync(confirm);
		assertThat(second.getDisabledCount()).isEqualTo(1);
		assertThat(APISIX.last("PATCH", "/apisix/admin/routes/lucidx_order_query")).isNotNull();
	}

	private ApiKeyCreateCmd createCmd(String customerCode) {
		ApiKeyCreateCmd cmd = new ApiKeyCreateCmd();
		cmd.setCustomerCode(customerCode);
		cmd.setCustomerName("客户" + customerCode);
		cmd.setCustomerType("ENTERPRISE");
		cmd.setContactPerson("Tiger");
		cmd.setContactEmail("tiger@example.com");
		cmd.setRegion("华东");
		cmd.setExtJson("{\"source\":\"test\"}");
		return cmd;
	}

	private OpenApiRouteCreateCmd routeCmd(String routeKey) {
		OpenApiRouteCreateCmd cmd = new OpenApiRouteCreateCmd();
		cmd.setRouteKey(routeKey);
		cmd.setRouteName("接口" + routeKey);
		cmd.setModule("test");
		cmd.setHttpMethod("GET");
		cmd.setUri("/" + routeKey);
		cmd.setHosts(List.of("api.local"));
		cmd.setUpstreamNodes(List.of(new UpstreamNode("demo-app", 5678, 1)));
		cmd.setAclEnabled(true);
		return cmd;
	}

	private static String temporaryKey() {
		byte[] material = new byte[32];
		new SecureRandom().nextBytes(material);
		return Base64.getEncoder().encodeToString(material);
	}
}
