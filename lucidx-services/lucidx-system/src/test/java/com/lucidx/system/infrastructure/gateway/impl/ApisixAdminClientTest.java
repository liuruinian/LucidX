package com.lucidx.system.infrastructure.gateway.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.system.domain.model.value.ApisixRouteSpec;
import com.lucidx.system.domain.model.value.UpstreamNode;
import com.lucidx.system.infrastructure.config.ApiKeyProperties;
import com.lucidx.system.support.ApisixAdminStub;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("APISIX Admin 客户端协议")
class ApisixAdminClientTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private ApisixAdminStub stub;
    private ApisixAdminClient client;

    @BeforeEach
    void setUp() {
        stub = ApisixAdminStub.start();
        ApiKeyProperties properties = new ApiKeyProperties();
        properties.setApisixAdminUrl(stub.url());
        properties.setApisixAdminKey("test-admin-key");
        client = new ApisixAdminClient(properties);
    }

    @AfterEach
    void tearDown() {
        stub.close();
    }

    @Test
    @DisplayName("预检携带 X-API-KEY 请求 Admin API")
    void preflightShouldCallAdminApi() {
        client.preflight();

        ApisixAdminStub.RecordedRequest request = stub.last("GET", "/apisix/admin/routes");
        assertThat(request).isNotNull();
        assertThat(request.apiKey()).isEqualTo("test-admin-key");
        assertThat(request.path()).contains("page=1");
    }

    @Test
    @DisplayName("写入 Consumer 与 HMAC 凭证的路径和 body 符合 APISIX 3.21")
    void consumerAndCredentialWireFormat() throws Exception {
        client.upsertConsumer("ak_demo", Map.of("ak_routes", "user_list", "lucidx-managed", "true"));
        ApisixAdminStub.RecordedRequest consumer = stub.last("PUT", "/apisix/admin/consumers");
        client.upsertCredential("ak_demo", "sk_secret");

        assertThat(consumer.path()).isEqualTo("/apisix/admin/consumers");
        JsonNode consumerBody = objectMapper.readTree(consumer.body());
        assertThat(consumerBody.path("username").asText()).isEqualTo("ak_demo");
        assertThat(consumerBody.path("labels").path("ak_routes").asText()).isEqualTo("user_list");

        ApisixAdminStub.RecordedRequest credential = stub.last("PUT",
                "/apisix/admin/consumers/ak_demo/credentials/lucidx-hmac-ak_demo");
        assertThat(credential).isNotNull();
        JsonNode credentialBody = objectMapper.readTree(credential.body());
        assertThat(credentialBody.path("plugins").path("hmac-auth").path("key_id").asText())
                .isEqualTo("ak_demo");
        assertThat(credentialBody.path("plugins").path("hmac-auth").path("secret_key").asText())
                .isEqualTo("sk_secret");
    }

    @Test
    @DisplayName("同步路由写入 hmac-auth + acl + 上游 + managed 标签")
    void routeWireFormat() throws Exception {
        ApisixRouteSpec spec = new ApisixRouteSpec("lucidx_user_list", "user_list", "用户列表", "GET",
                "/system/user/page", List.of("api.local"),
                List.of(new UpstreamNode("demo-app", 5678, 1)), "upstream.local", true);

        client.upsertRoute(spec);

        ApisixAdminStub.RecordedRequest request = stub.last("PUT",
                "/apisix/admin/routes/lucidx_user_list");
        assertThat(request).isNotNull();
        JsonNode body = objectMapper.readTree(request.body());
        assertThat(body.path("uri").asText()).isEqualTo("/system/user/page");
        assertThat(body.path("methods").get(0).asText()).isEqualTo("GET");
        assertThat(body.path("status").asInt()).isEqualTo(1);
        assertThat(body.path("plugins").has("hmac-auth")).isTrue();
        assertThat(body.path("plugins").path("acl").path("allow_labels").path("ak_routes").get(0).asText())
                .isEqualTo("user_list");
        assertThat(body.path("plugins").path("acl").path("rejected_code").asInt()).isEqualTo(403);
        assertThat(body.path("upstream").path("nodes").path("demo-app:5678").asInt()).isEqualTo(1);
        assertThat(body.path("upstream").path("upstream_host").asText()).isEqualTo("upstream.local");
        assertThat(body.path("labels").path("lucidx-managed").asText()).isEqualTo("true");
        assertThat(body.path("labels").path("lucidx-route-key").asText()).isEqualTo("user_list");
    }

    @Test
    @DisplayName("ACL 未启用时路由同步为停用，避免无 ACL 裸奔")
    void aclDisabledShouldSyncAsDisabled() throws Exception {
        ApisixRouteSpec spec = new ApisixRouteSpec("lucidx_open", "open", "开放", "GET", "/open",
                List.of(), List.of(new UpstreamNode("demo-app", 5678, 1)), "", false);

        client.upsertRoute(spec);

        JsonNode body = objectMapper.readTree(stub.last("PUT", "/apisix/admin/routes/lucidx_open").body());
        assertThat(body.path("status").asInt()).isZero();
    }

    @Test
    @DisplayName("删除凭证与 Consumer 使用对应 DELETE 路径")
    void deletePaths() {
        client.deleteCredential("ak_demo");
        client.deleteConsumer("ak_demo");

        assertThat(stub.last("DELETE", "/apisix/admin/consumers/ak_demo/credentials/lucidx-hmac-ak_demo"))
                .isNotNull();
        assertThat(stub.last("DELETE", "/apisix/admin/consumers/ak_demo")).isNotNull();
    }
}
