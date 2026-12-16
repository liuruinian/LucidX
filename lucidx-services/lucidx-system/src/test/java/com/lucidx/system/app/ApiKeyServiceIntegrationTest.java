package com.lucidx.system.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.ApiKeyAuthorizeCmd;
import com.lucidx.system.app.dto.ApiKeyBindCmd;
import com.lucidx.system.app.dto.ApiKeyCreateCmd;
import com.lucidx.system.app.dto.ApiKeyPageQuery;
import com.lucidx.system.app.dto.ApiKeyUpdateCmd;
import com.lucidx.system.app.dto.OpenApiRouteCreateCmd;
import com.lucidx.system.app.dto.OpenApiRouteSyncCmd;
import com.lucidx.system.app.dto.OpenApiRouteUpdateCmd;
import com.lucidx.system.app.dto.UserUpdateCmd;
import com.lucidx.system.app.service.ApiKeyCommandService;
import com.lucidx.system.app.service.ApiKeyQueryService;
import com.lucidx.system.app.service.ApiKeySyncService;
import com.lucidx.system.app.service.OpenApiRouteService;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.vo.ApiKeySecretVO;
import com.lucidx.system.app.vo.ApiKeySyncResultVO;
import com.lucidx.system.app.vo.ApiKeyVO;
import com.lucidx.system.app.vo.OpenApiRouteSyncResultVO;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.OpenApiRouteGateway;
import com.lucidx.system.domain.model.entity.ApiKeyBind;
import com.lucidx.system.domain.model.value.UpstreamNode;
import com.lucidx.system.support.ApisixAdminStub;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.util.Base64;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("API-Key 端到端（真实 PG + APISIX Admin Stub）")
class ApiKeyServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

    private static final LxTenant TENANT_A = LxTenant.of(9001L, "tenant-a", IsolationMode.ROW, 0L);
    private static final LxTenant TENANT_B = LxTenant.of(9002L, "tenant-b", IsolationMode.ROW, 0L);
    private static final long USER_A = 9101L;
    private static final long USER_B = 9102L;
    private static final String MASTER_KEY = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes());
    private static final ApisixAdminStub APISIX = ApisixAdminStub.start();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Autowired
    private ApiKeyCommandService commandService;
    @Autowired
    private ApiKeyQueryService queryService;
    @Autowired
    private OpenApiRouteService routeService;
    @Autowired
    private ApiKeySyncService syncService;
    @Autowired
    private ApiKeyBindGateway bindGateway;
    @Autowired
    private OpenApiRouteGateway routeGateway;
    @Autowired
    private UserCommandService userCommandService;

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
        jdbcTemplate.execute("truncate table apisix_ak_custom_routes, apisix_openapi_routes, "
                + "apisix_ak_custom_binds");
        jdbcTemplate.update("delete from lx_sys_user where tenant_id in (?, ?)", 9001L, 9002L);
        jdbcTemplate.update("delete from lx_sys_tenant where id in (?, ?)", 9001L, 9002L);
        jdbcTemplate.update("insert into lx_sys_tenant(id, tenant_code, tenant_name) values (9001, 'tenant-a', '租户A')");
        jdbcTemplate.update("insert into lx_sys_tenant(id, tenant_code, tenant_name) values (9002, 'tenant-b', '租户B')");
        jdbcTemplate.update("insert into lx_sys_user(id, tenant_id, username, password_hash, nickname, status) "
                + "values (9101, 9001, 'alice', '$2a$10$abcdefghijklmnopqrstuv', 'Alice', 'ACTIVE')");
        jdbcTemplate.update("insert into lx_sys_user(id, tenant_id, username, password_hash, nickname, status) "
                + "values (9102, 9002, 'bob', '$2a$10$abcdefghijklmnopqrstuv', 'Bob', 'ACTIVE')");
        APISIX.clear();
    }

    @Test
    @DisplayName("新建 API-Key：密文落库、APISIX Consumer+凭证同步、跨租户不可见")
    void createShouldEncryptAndSyncConsumer() throws Exception {
        AtomicReference<ApiKeySecretVO> created = new AtomicReference<>();
        TenantContextHolder.runWith(TENANT_A, () -> created.set(commandService.create(createCmd("C001"))));
        ApiKeySecretVO secret = created.get();

        assertThat(secret.getAppKey()).startsWith("ak_");
        assertThat(secret.getSecret()).startsWith("sk_");
        String dbCipher = jdbcTemplate.queryForObject(
                "select secret_key from apisix_ak_custom_binds where id = ?", String.class, secret.getId());
        assertThat(dbCipher).startsWith("AK:v1:").doesNotContain(secret.getSecret());

        ApiKeyBind bind = TenantContextHolder.callWith(TENANT_A, () -> bindGateway.findById(secret.getId()).orElseThrow());
        assertThat(bind.getTenantId()).isEqualTo(9001L);
        assertThat(bind.getTenantCode()).isEqualTo("tenant-a");
        assertThat(bind.getBindStatus()).isZero();
        assertThat(bind.getStatus()).isEqualTo(1);

        ApisixAdminStub.RecordedRequest consumer = APISIX.lastExact("PUT", "/apisix/admin/consumers");
        assertThat(consumer).isNotNull();
        JsonNode consumerBody = OBJECT_MAPPER.readTree(consumer.body());
        assertThat(consumerBody.path("username").asText()).isEqualTo(secret.getAppKey());
        assertThat(consumerBody.path("labels").path("ak_routes").asText()).isEqualTo("__none__");

        ApisixAdminStub.RecordedRequest credential = APISIX.last("PUT",
                "/apisix/admin/consumers/" + secret.getAppKey() + "/credentials/lucidx-hmac-" + secret.getAppKey());
        assertThat(credential).isNotNull();
        assertThat(OBJECT_MAPPER.readTree(credential.body()).path("plugins").path("hmac-auth")
                .path("secret_key").asText()).isEqualTo(secret.getSecret());

        PageResult<ApiKeyVO> pageA = TenantContextHolder.callWith(TENANT_A, () -> queryService.page(new ApiKeyPageQuery()));
        assertThat(pageA.total()).isEqualTo(1L);
        assertThat(pageA.records().get(0).getTenantCode()).isEqualTo("tenant-a");
        assertThat(pageA.records().get(0).getTenantId()).isEqualTo(9001L);

        PageResult<ApiKeyVO> pageB = TenantContextHolder.callWith(TENANT_B, () -> queryService.page(new ApiKeyPageQuery()));
        assertThat(pageB.total()).isZero();
    }

    @Test
    @DisplayName("绑定 + 授权：消费者标签写入路由码；用户禁用事件后自动收紧为 __none__")
    void bindAuthorizeAndDisableUserShouldSyncLabels() throws Exception {
        AtomicReference<Long> bindId = new AtomicReference<>();
        Long routeId = TenantContextHolder.callWith(TENANT_A, () -> routeService.create(routeCmd("user_page")));
        ApiKeySecretVO secret = TenantContextHolder.callWith(TENANT_A, () -> commandService.create(createCmd("C002")));
        bindId.set(secret.getId());

        ApiKeyBindCmd bindCmd = new ApiKeyBindCmd();
        bindCmd.setUserId(USER_A);
        TenantContextHolder.runWith(TENANT_A, () -> commandService.bind(secret.getId(), bindCmd));
        JsonNode afterBind = OBJECT_MAPPER.readTree(APISIX.lastExact("PUT", "/apisix/admin/consumers").body());
        assertThat(afterBind.path("labels").path("ak_routes").asText()).isEqualTo("__none__");

        ApiKeyAuthorizeCmd authorizeCmd = new ApiKeyAuthorizeCmd();
        authorizeCmd.setRouteIds(List.of(routeId));
        ApiKeySyncResultVO syncResult = TenantContextHolder.callWith(TENANT_A,
                () -> commandService.saveRoutes(secret.getId(), authorizeCmd));
        assertThat(syncResult.getEffectiveRoutes()).containsExactly("user_page");
        JsonNode afterAuth = OBJECT_MAPPER.readTree(APISIX.lastExact("PUT", "/apisix/admin/consumers").body());
        assertThat(afterAuth.path("labels").path("ak_routes").asText()).isEqualTo("user_page");

        // 跨租户用户不能绑定
        ApiKeyBindCmd crossTenant = new ApiKeyBindCmd();
        crossTenant.setUserId(USER_B);
        TenantContextHolder.runWith(TENANT_A, () -> assertThatThrownBy(
                () -> commandService.bind(secret.getId(), crossTenant)).isInstanceOf(ServiceException.class));

        // 用户禁用 -> 事务提交后事件刷新消费者标签
        UserUpdateCmd userUpdate = new UserUpdateCmd();
        userUpdate.setId(USER_A);
        userUpdate.setNickname("Alice");
        userUpdate.setStatus("DISABLED");
        TenantContextHolder.runWith(TENANT_A, () -> userCommandService.update(userUpdate));

        JsonNode afterDisable = OBJECT_MAPPER.readTree(APISIX.lastExact("PUT", "/apisix/admin/consumers").body());
        assertThat(afterDisable.path("labels").path("ak_routes").asText()).isEqualTo("__none__");
        ApiKeyBind bind = TenantContextHolder.callWith(TENANT_A, () -> bindGateway.findById(secret.getId()).orElseThrow());
        List<String> effective = TenantContextHolder.callWith(TENANT_A, () -> syncService.effectiveRouteKeys(bind));
        assertThat(effective).isEmpty();
    }

    @Test
    @DisplayName("更新副本：同 AppKey 覆盖凭证 Secret，旧 Secret 不再被写入")
    void rotateSecretShouldOverwriteCredential() throws Exception {
        ApiKeySecretVO created = TenantContextHolder.callWith(TENANT_A, () -> commandService.create(createCmd("C003")));
        ApiKeySecretVO rotated = TenantContextHolder.callWith(TENANT_A, () -> commandService.rotateSecret(created.getId()));

        assertThat(rotated.getAppKey()).isEqualTo(created.getAppKey());
        assertThat(rotated.getSecret()).isNotEqualTo(created.getSecret());
        ApisixAdminStub.RecordedRequest credential = APISIX.last("PUT",
                "/apisix/admin/consumers/" + created.getAppKey() + "/credentials/lucidx-hmac-" + created.getAppKey());
        assertThat(credential).isNotNull();
        assertThat(OBJECT_MAPPER.readTree(credential.body()).path("plugins").path("hmac-auth")
                .path("secret_key").asText()).isEqualTo(rotated.getSecret());
    }

    @Test
    @DisplayName("删除 API-Key：清理 APISIX 凭证/Consumer 与授权关系并物理删除记录")
    void deleteShouldCleanupApisixAndRemoveRowPhysically() throws Exception {
        ApiKeySecretVO created = TenantContextHolder.callWith(TENANT_A, () -> commandService.create(createCmd("C004")));
        TenantContextHolder.runWith(TENANT_A, () -> commandService.delete(created.getId()));

        assertThat(APISIX.last("DELETE", "/apisix/admin/consumers/" + created.getAppKey()
                + "/credentials/lucidx-hmac-" + created.getAppKey())).isNotNull();
        assertThat(APISIX.last("DELETE", "/apisix/admin/consumers/" + created.getAppKey())).isNotNull();
        Long remaining = jdbcTemplate.queryForObject(
                "select count(*) from apisix_ak_custom_binds where id = ?", Long.class, created.getId());
        assertThat(remaining).isZero();
        Long relations = jdbcTemplate.queryForObject(
                "select count(*) from apisix_ak_custom_routes where bind_id = ?", Long.class, created.getId());
        assertThat(relations).isZero();
        assertThat(TenantContextHolder.callWith(TENANT_A, () -> queryService.page(new ApiKeyPageQuery())).total()).isZero();
    }

    @Test
    @DisplayName("同步 API 路由：必须确认 ACL；路由带 hmac-auth/acl；停用路由同步 PATCH status=0")
    void syncRoutesShouldUpsertAclRouteAndDisable() throws Exception {
        TenantContextHolder.runWith(TENANT_A, () -> routeService.create(routeCmd("order_query")));
        OpenApiRouteSyncCmd unconfirmed = new OpenApiRouteSyncCmd();
        unconfirmed.setConfirmAcl(false);
        assertThatThrownBy(() -> routeService.sync(unconfirmed)).isInstanceOf(ServiceException.class);

        OpenApiRouteSyncCmd confirm = new OpenApiRouteSyncCmd();
        confirm.setConfirmAcl(true);
        confirm.setCleanup(true);
        OpenApiRouteSyncResultVO result = routeService.sync(confirm);
        assertThat(result.getCreatedCount()).isEqualTo(1);
        assertThat(result.getFailedCount()).isZero();

        ApisixAdminStub.RecordedRequest put = APISIX.last("PUT", "/apisix/admin/routes/lucidx_order_query");
        assertThat(put).isNotNull();
        JsonNode body = OBJECT_MAPPER.readTree(put.body());
        assertThat(body.path("plugins").has("hmac-auth")).isTrue();
        assertThat(body.path("plugins").path("acl").path("allow_labels").path("ak_routes").get(0).asText())
                .isEqualTo("order_query");

        Long routeId = TenantContextHolder.callWith(TENANT_A, () -> routeGateway.listActive().get(0).getId());
        // 通过领域状态切换验证停用同步
        var route = routeGateway.findById(routeId).orElseThrow().changeStatus("DISABLED");
        routeGateway.update(route);
        APISIX.clear();
        OpenApiRouteSyncResultVO second = routeService.sync(confirm);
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
}
