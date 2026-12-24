package com.lucidx.system.infrastructure.gateway.impl;

import java.util.List;
import java.util.Map;

import com.lucidx.common.core.ServiceException;
import com.lucidx.system.config.ApiKeyProperties;
import com.lucidx.system.domain.model.value.ApisixRouteSpec;
import com.lucidx.system.domain.model.value.GatewayDebugResponse;
import com.lucidx.system.domain.model.value.UpstreamNode;
import com.lucidx.system.support.ApisixAdminStub;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("APISIX Admin 客户端协议")
class ApisixAdminClientTest {

	private final ObjectMapper objectMapper = new ObjectMapper();
	private ApisixAdminStub stub;
	private final ApisixHttpTransport transport = new ApisixHttpTransport();
	private ApisixAdminClient client;

	@BeforeEach
	void setUp() {
		this.stub = ApisixAdminStub.start();
		ApiKeyProperties properties = new ApiKeyProperties();
		properties.setApisixAdminUrl(this.stub.url());
		properties.setApisixAdminKey("test-admin-key");
		this.client = new ApisixAdminClient(properties,
			tools.jackson.databind.json.JsonMapper.builder().build(), this.transport);
	}

	@AfterEach
	void tearDown() {
		this.transport.close();
		this.stub.close();
	}

	@Test
	@DisplayName("预检携带 X-API-KEY 请求 Admin API")
	void preflightShouldCallAdminApi() {
		this.client.preflight();

		ApisixAdminStub.RecordedRequest request = this.stub.last("GET", "/apisix/admin/routes");
		assertThat(request).isNotNull();
		assertThat(request.apiKey()).isEqualTo("test-admin-key");
		assertThat(request.path()).contains("page=1");
	}

	@Test
	void preflightAcceptsEmptyApisixRouteObject() {
		this.stub.respond(200, "{\"total\":0,\"list\":{}}");
		this.client.preflight();
	}

	@Test
	@DisplayName("写入 Consumer 与 HMAC 凭证的路径和 body 符合 APISIX 3.21")
	void consumerAndCredentialWireFormat() throws Exception {
		this.client.upsertConsumer("ak_demo", Map.of("ak_routes", "user_list", "lucidx-managed", "true"));
		ApisixAdminStub.RecordedRequest consumer = this.stub.last("PUT", "/apisix/admin/consumers");
		this.client.upsertCredential("ak_demo", "sk_secret");

		assertThat(consumer.path()).isEqualTo("/apisix/admin/consumers");
		JsonNode consumerBody = this.objectMapper.readTree(consumer.body());
		assertThat(consumerBody.path("username").asString()).isEqualTo("ak_demo");
		assertThat(consumerBody.path("labels").path("ak_routes").asString()).isEqualTo("user_list");

		ApisixAdminStub.RecordedRequest credential = this.stub.last("PUT",
			"/apisix/admin/consumers/ak_demo/credentials/lucidx-hmac-ak_demo");
		assertThat(credential).isNotNull();
		JsonNode credentialBody = this.objectMapper.readTree(credential.body());
		assertThat(credentialBody.path("plugins").path("hmac-auth").path("key_id").asString())
			.isEqualTo("ak_demo");
		assertThat(credentialBody.path("plugins").path("hmac-auth").path("secret_key").asString())
			.isEqualTo("sk_secret");
	}

	@Test
	@DisplayName("同步路由写入 hmac-auth + acl + 上游 + managed 标签")
	void routeWireFormat() throws Exception {
		ApisixRouteSpec spec = new ApisixRouteSpec("lucidx_user_list", "user_list", "用户列表", "GET",
			"/system/user/page", List.of("api.local"),
			List.of(new UpstreamNode("demo-app", 5678, 1)), "upstream.local", true);

		this.client.upsertRoute(spec);

		ApisixAdminStub.RecordedRequest request = this.stub.last("PUT",
			"/apisix/admin/routes/lucidx_user_list");
		assertThat(request).isNotNull();
		JsonNode body = this.objectMapper.readTree(request.body());
		assertThat(body.path("uri").asString()).isEqualTo("/system/user/page");
		assertThat(body.path("methods").get(0).asString()).isEqualTo("GET");
		assertThat(body.path("status").asInt()).isEqualTo(1);
		assertThat(body.path("plugins").has("hmac-auth")).isTrue();
		assertThat(body.path("plugins").path("acl").path("allow_labels").path("ak_routes").get(0).asString())
			.isEqualTo("user_list");
		assertThat(body.path("plugins").path("acl").path("rejected_code").asInt()).isEqualTo(403);
		assertThat(body.path("upstream").path("nodes").path("demo-app:5678").asInt()).isEqualTo(1);
		assertThat(body.path("upstream").path("upstream_host").asString()).isEqualTo("upstream.local");
		assertThat(body.path("labels").path("lucidx-managed").asString()).isEqualTo("true");
		assertThat(body.path("labels").path("lucidx-route-key").asString()).isEqualTo("user_list");
	}

	@Test
	@DisplayName("ACL 未启用时路由同步为停用，避免无 ACL 裸奔")
	void aclDisabledShouldSyncAsDisabled() throws Exception {
		ApisixRouteSpec spec = new ApisixRouteSpec("lucidx_open", "open", "开放", "GET", "/open",
			List.of(), List.of(new UpstreamNode("demo-app", 5678, 1)), "", false);

		this.client.upsertRoute(spec);

		JsonNode body = this.objectMapper.readTree(this.stub.last("PUT", "/apisix/admin/routes/lucidx_open").body());
		assertThat(body.path("status").asInt()).isZero();
	}

	@Test
	void adminRejectsUntrustedErrorMessagesAndMalformedResponses() {
		this.stub.respond(500, "private-detail");
		assertThatThrownBy(() -> this.client.upsertCredential("ak_demo", "opaque"))
			.isInstanceOf(ServiceException.class).hasMessageNotContaining("private-detail")
			.hasMessageContaining("500").hasCauseInstanceOf(Exception.class);
		this.stub.respond(200, "{\"private-detail\":bad");
		assertThatThrownBy(this.client::listManagedRoutes)
			.isInstanceOf(ServiceException.class).hasMessageNotContaining("private-detail")
			.hasCauseInstanceOf(Exception.class);
	}

	@Test
	void listRejectsExcessiveTotalsAndIncompleteResultsBeforeCleanup() {
		for (String payload : List.of("{\"total\":50001,\"list\":[]}", "{\"total\":1,\"list\":{}}",
				"{\"total\":1,\"list\":[]}", "{\"list\":[],\"padding\":\"" + "x".repeat(4_194_304) + "\"}")) {
			this.stub.respond(200, payload);
			assertThatThrownBy(this.client::listManagedRoutes).isInstanceOf(ServiceException.class);
		}
	}

	@Test
	void emptyApisixRouteListMayUseAnObjectInsteadOfAnArray() {
		this.stub.respond(200, "{\"total\":0,\"list\":{}}");
		assertThat(this.client.listManagedRoutes()).isEmpty();
	}

	@Test
	void listIncludesOnlyManagedRoutesWithSafeUniqueIds() {
		this.stub.respond(200, """
			{"total":2,"list":[{"value":{"id":"other"}},{"value":{"id":"lucidx_demo",
			"labels":{"lucidx-managed":"true","lucidx-route-key":"demo"}}}]}
			""");
		assertThat(this.client.listManagedRoutes()).hasSize(1).first()
			.satisfies(route -> assertThat(route.id()).isEqualTo("lucidx_demo"));

		for (String id : List.of("", "../outside", "a/b", "unsafe?x")) {
			this.stub.respond(200, """
				{"total":1,"list":[{"value":{"id":"%s","labels":{"lucidx-managed":"true"}}}]}
				""".formatted(id));
			assertThatThrownBy(this.client::listManagedRoutes).isInstanceOf(ServiceException.class);
		}
	}

	@Test
	void rejectsUrisThatCouldLeakAdminCredentials() {
		for (String url : List.of("//host", "http://user@host", "http://host?q", "file:///tmp",
				"http://host#part", "https://host:70000")) {
			ApiKeyProperties properties = new ApiKeyProperties();
			properties.setApisixAdminUrl(url);
			assertThatThrownBy(() -> new ApisixAdminClient(properties,
				tools.jackson.databind.json.JsonMapper.builder().build(), this.transport))
				.isInstanceOf(IllegalArgumentException.class);
		}
	}

	@Test
	void debugOnlyForwardsSignatureAndDateToTheConfiguredGateway() {
		ApiKeyProperties properties = new ApiKeyProperties();
		properties.setApisixGatewayUrl(this.stub.url());
		ApisixGatewayClient gateway = new ApisixGatewayClient(properties, this.transport);
		this.stub.respond(200, "x".repeat(1024 * 128));
		GatewayDebugResponse response = gateway.send("GET", "/apisix/admin/debug?key=value",
			Map.of("Date", "Mon, 01 Jan 2024 12:00:00 GMT", "Authorization", "Signature opaque",
				"X-API-KEY", "not-for-gateway", "Cookie", "not-for-gateway"), "");
		assertThat(this.stub.last("GET", "/apisix/admin/debug").apiKey()).isNull();
		assertThat(response.body()).hasSizeLessThan(66_000).endsWith("[truncated]");
		assertThat(response.toString()).doesNotContain("xxxxxxxxxxxx");
		for (String path : List.of("//second.host", "/secret#private-part", "/invalid path",
				"/bad%format", "/../outside", "/bad\\path")) {
			assertThatThrownBy(() -> gateway.send("GET", path, Map.of(), ""))
				.isInstanceOf(ServiceException.class).hasMessageNotContaining(path);
		}
		assertThat(this.stub.requests()).hasSize(1);
	}

	@Test
	void failedWritesAreNotRetriedByTheHttpLibrary() {
		this.stub.respond(503, "unavailable");
		assertThatThrownBy(() -> this.client.upsertCredential("ak_demo", "opaque"))
			.isInstanceOf(ServiceException.class);
		assertThat(this.stub.requests()).hasSize(1);
	}

	@Test
	void deleteIgnoresOnlyMissingResourcesAndRejectsRedirects() {
		this.stub.respond(404, "{}");
		this.client.deleteCredential("ak_demo");
		this.client.deleteConsumer("ak_demo");
		this.client.deleteRoute("managed");
		this.stub.respond(302, "{}");
		assertThatThrownBy(() -> this.client.deleteRoute("managed"))
			.isInstanceOf(ServiceException.class);
		assertThat(this.stub.requests()).hasSize(4);
	}

	@Test
	@DisplayName("删除凭证与 Consumer 使用对应 DELETE 路径")
	void deletePaths() {
		this.client.deleteCredential("ak_demo");
		this.client.deleteConsumer("ak_demo");

		assertThat(this.stub.last("DELETE", "/apisix/admin/consumers/ak_demo/credentials/lucidx-hmac-ak_demo"))
			.isNotNull();
		assertThat(this.stub.last("DELETE", "/apisix/admin/consumers/ak_demo")).isNotNull();
	}
}
