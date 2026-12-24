package com.lucidx.system.app;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.DeveloperPortalVerifyCmd;
import com.lucidx.system.app.service.DeveloperPortalService;
import com.lucidx.system.app.service.support.ApiKeySecretCipher;
import com.lucidx.system.app.service.support.DeveloperPrincipal;
import com.lucidx.system.app.vo.DeveloperPortalProfileVO;
import com.lucidx.system.app.vo.DeveloperPortalRouteVO;
import com.lucidx.system.app.vo.DeveloperPortalVerifyVO;
import com.lucidx.system.config.ApiKeyProperties;
import com.lucidx.system.config.DeveloperPortalProperties;
import com.lucidx.system.domain.gateway.ApiKeyBindGateway;
import com.lucidx.system.domain.gateway.ApisixGatewayPort;
import com.lucidx.system.domain.gateway.DeveloperPortalReplayGateway;
import com.lucidx.system.domain.gateway.OpenApiRouteGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("OpenAPI 开发者门户（真实 PG + Gateway Stub）")
class DeveloperPortalIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final long TENANT_A = 9601L;

	private static final long USER_A = 9611L;

	private static final String APP_KEY = "ak_portal_demo";

	private static final String SECRET = temporarySecret();

	private static final String MASTER_KEY = temporaryKey();

	private static final GatewayStub GATEWAY = GatewayStub.start();

	private final DeveloperPortalService portal;

	private final ApiKeySecretCipher cipher;

	private final ApplicationContext context;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("lucidx.apikey.master-key", () -> MASTER_KEY);
		registry.add("lucidx.apikey.current-key-id", () -> "v1");
		registry.add("lucidx.apikey.versioned-envelope-enabled", () -> "false");
		registry.add("lucidx.apikey.reconcile-enabled", () -> "false");
		registry.add("lucidx.apikey.apisix-gateway-url", GATEWAY::url);
		registry.add("lucidx.developer-portal.enabled", () -> "true");
		registry.add("lucidx.developer-portal.max-clock-skew-seconds", () -> "300");
		registry.add("lucidx.developer-portal.replay-ttl-seconds", () -> "600");
	}

	@AfterAll
	static void stopGateway() {
		GATEWAY.close();
	}

	@AfterEach
	void cleanData() {
		this.jdbcTemplate.execute("truncate table lx_sys_developer_replay, apisix_ak_custom_routes, "
			+ "apisix_openapi_routes, apisix_ak_custom_binds");
		this.jdbcTemplate.update("delete from lx_sys_user where id = ?", USER_A);
		this.jdbcTemplate.update("delete from lx_sys_tenant where id = ?", TENANT_A);
	}

	@BeforeEach
	void resetData() {
		SecurityContextHolder.clearContext();
		this.jdbcTemplate.execute("truncate table lx_sys_developer_replay, apisix_ak_custom_routes, "
			+ "apisix_openapi_routes, apisix_ak_custom_binds");
		this.jdbcTemplate.update("delete from lx_sys_user where id = ?", USER_A);
		this.jdbcTemplate.update("delete from lx_sys_tenant where id = ?", TENANT_A);
		this.jdbcTemplate.update("insert into lx_sys_tenant(id, tenant_code, tenant_name) "
			+ "values (?, 'portal-a', '租户A')", TENANT_A);
		this.jdbcTemplate.update("insert into lx_sys_user(id, tenant_id, username, password_hash, nickname, status) "
			+ "values (?, ?, 'alice', '$2a$10$abcdefghijklmnopqrstuv', 'Alice', 'ACTIVE')", USER_A, TENANT_A);
		long bindId = IdGenerator.nextId();
		this.jdbcTemplate.update("""
			insert into apisix_ak_custom_binds
				(id, tenant_id, customer_code, customer_name, app_key, secret_key, user_id,
				bind_status, bind_time, status, sync_status, version)
			values (?, ?, 'PORTAL', 'Portal Customer', ?, ?, ?, 1, now(), 1, 'SYNCED', 0)
			""", bindId, TENANT_A, APP_KEY, this.cipher.encrypt(SECRET), USER_A);
		long routeId = IdGenerator.nextId();
		this.jdbcTemplate.update("""
			insert into apisix_openapi_routes
				(id, route_key, route_name, module, http_method, uri, upstream_nodes, acl_enabled,
				status, sync_status, version)
			values (?, 'demo_items', 'Demo Items', 'demo', 'GET', '/demo/items',
				'[{"host":"127.0.0.1","port":65500,"weight":1}]'::jsonb, true, 'ACTIVE', 'SYNCED', 0)
			""", routeId);
		this.jdbcTemplate.update("insert into apisix_ak_custom_routes(bind_id, route_id) values (?, ?)",
			bindId, routeId);
		GATEWAY.clear();
	}

	@Autowired
	DeveloperPortalIntegrationTest(JdbcTemplate jdbcTemplate, DeveloperPortalService portal,
			ApiKeySecretCipher cipher, ApplicationContext context) {
		super(jdbcTemplate);
		this.portal = portal;
		this.cipher = cipher;
		this.context = context;
	}

	@Test
	@DisplayName("有效 HMAC 建立门户身份，档案与路由不泄露 Secret")
	void validHmacShouldExposeScopedProfileAndRoutes() throws Exception {
		String target = "/openapi/developer/profile?case=valid";
		Signed signed = signed("GET", target);
		DeveloperPrincipal principal = this.portal.authenticate(APP_KEY, "GET",
			target, signed.date(), signed.authorization());
		authenticate(principal);

		DeveloperPortalProfileVO profile = TenantContextHolder.callWith(principal.tenant(), this.portal::profile);
		List<DeveloperPortalRouteVO> routes = TenantContextHolder.callWith(principal.tenant(), this.portal::routes);

		assertThat(profile.appKey()).isEqualTo(APP_KEY);
		assertThat(profile.tenantId()).isEqualTo(TENANT_A);
		assertThat(profile.username()).isEqualTo("alice");
		assertThat(profile.toString()).doesNotContain(SECRET);
		assertThat(routes).singleElement().satisfies(route -> {
			assertThat(route.routeKey()).isEqualTo("demo_items");
			assertThat(route.uri()).isEqualTo("/demo/items");
		});
	}

	@Test
	@DisplayName("错误签名、过期时间与重放均失败关闭")
	void invalidStaleAndReplayedSignaturesShouldFail() throws Exception {
		String target = "/openapi/developer/profile?case=replay";
		Signed valid = signed("GET", target);
		String wrong = valid.authorization().replaceFirst("signature=\"[^\"]+\"",
			"signature=\"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA\"");
		assertThatThrownBy(() -> this.portal.authenticate(APP_KEY, "GET", target,
			valid.date(), wrong)).isInstanceOf(ServiceException.class);

		String staleDate = ZonedDateTime.ofInstant(Instant.now().minusSeconds(600), ZoneOffset.UTC)
			.format(DateTimeFormatter.RFC_1123_DATE_TIME);
		Signed stale = signed("GET", target, staleDate);
		assertThatThrownBy(() -> this.portal.authenticate(APP_KEY, "GET", target,
			stale.date(), stale.authorization())).isInstanceOf(ServiceException.class);

		this.portal.authenticate(APP_KEY, "GET", target, valid.date(), valid.authorization());
		assertThatThrownBy(() -> this.portal.authenticate(APP_KEY, "GET", target,
			valid.date(), valid.authorization())).isInstanceOf(ServiceException.class);
	}

	@Test
	@DisplayName("Base64 填充变体解码为同一签名时仍判定为重放")
	void equivalentBase64SignatureShouldBeRejectedAsReplay() throws Exception {
		String target = "/openapi/developer/profile?case=base64-replay";
		Signed valid = signed("GET", target);
		this.portal.authenticate(APP_KEY, "GET", target, valid.date(), valid.authorization());
		String unpadded = valid.authorization().replaceFirst("signature=\"([^\"]+)=\"",
			"signature=\"$1\"");

		assertThatThrownBy(() -> this.portal.authenticate(APP_KEY, "GET", target,
			valid.date(), unpadded)).isInstanceOf(ServiceException.class);
	}

	@Test
	@DisplayName("同一签名在两个服务实例之间共享重放状态")
	void replayStateShouldBeSharedAcrossServiceInstances() throws Exception {
		String target = "/openapi/developer/profile?case=shared-replay";
		Signed valid = signed("GET", target);
		this.portal.authenticate(APP_KEY, "GET", target, valid.date(), valid.authorization());
		DeveloperPortalService second = secondPortal();

		assertThatThrownBy(() -> second.authenticate(APP_KEY, "GET", target,
			valid.date(), valid.authorization())).isInstanceOf(ServiceException.class);
	}

	@Test
	@DisplayName("API Key、绑定用户和租户状态变化立即使门户认证失败")
	void disabledKeyUserOrTenantShouldFailImmediately() throws Exception {
		String target = "/openapi/developer/profile?case=disabled";
		Signed signed = signed("GET", target);
		this.jdbcTemplate.update("update apisix_ak_custom_binds set status = 0 where app_key = ?", APP_KEY);
		assertThatThrownBy(() -> this.portal.authenticate(APP_KEY, "GET", target,
			signed.date(), signed.authorization())).isInstanceOf(ServiceException.class);

		this.jdbcTemplate.update("update apisix_ak_custom_binds set status = 1 where app_key = ?", APP_KEY);
		this.jdbcTemplate.update("update lx_sys_user set status = 'DISABLED' where id = ?", USER_A);
		assertThatThrownBy(() -> this.portal.authenticate(APP_KEY, "GET", target,
			signed.date(), signed.authorization())).isInstanceOf(ServiceException.class);

		this.jdbcTemplate.update("update lx_sys_user set status = 'ACTIVE' where id = ?", USER_A);
		this.jdbcTemplate.update("update lx_sys_tenant set expire_at = now() - interval '1 minute' where id = ?",
			TENANT_A);
		assertThatThrownBy(() -> this.portal.authenticate(APP_KEY, "GET", target,
			signed.date(), signed.authorization())).isInstanceOf(ServiceException.class);
	}

	@Test
	@DisplayName("未绑定 API Key 不能进入门户")
	void unboundKeyShouldFail() throws Exception {
		this.jdbcTemplate.update("update apisix_ak_custom_binds set user_id = null, bind_status = 0 where app_key = ?",
			APP_KEY);
		String target = "/openapi/developer/profile?case=unbound";
		Signed signed = signed("GET", target);

		assertThatThrownBy(() -> this.portal.authenticate(APP_KEY, "GET", target,
			signed.date(), signed.authorization())).isInstanceOf(ServiceException.class);
	}

	@Test
	@DisplayName("门户只返回已授权且非内部路由，调用验证先校验授权")
	void portalShouldHideInternalRoutesAndAuthorizeBeforeVerification() throws Exception {
		long internalId = IdGenerator.nextId();
		this.jdbcTemplate.update("""
			insert into apisix_openapi_routes
				(id, route_key, route_name, http_method, uri, upstream_nodes, acl_enabled, status, sync_status, version)
			values (?, 'internal_secret', 'Internal', 'GET', '/internal/secret',
				'[{"host":"127.0.0.1","port":65500,"weight":1}]'::jsonb, true, 'ACTIVE', 'SYNCED', 0)
			""", internalId);
		this.jdbcTemplate.update("insert into apisix_ak_custom_routes(bind_id, route_id) "
			+ "select id, ? from apisix_ak_custom_binds where app_key = ?", internalId, APP_KEY);
		String target = "/openapi/developer/profile?case=routes";
		Signed signed = signed("GET", target);
		DeveloperPrincipal principal = this.portal.authenticate(APP_KEY, "GET",
			target, signed.date(), signed.authorization());
		authenticate(principal);

		List<DeveloperPortalRouteVO> routes = TenantContextHolder.callWith(principal.tenant(), this.portal::routes);
		assertThat(routes).extracting(DeveloperPortalRouteVO::routeKey).doesNotContain("internal_secret");

		DeveloperPortalVerifyCmd allowed = new DeveloperPortalVerifyCmd();
		allowed.setMethod("GET");
		allowed.setPath("/demo/items");
		DeveloperPortalVerifyVO result = TenantContextHolder.callWith(principal.tenant(),
			() -> this.portal.verify(allowed));
		assertThat(result.status()).isEqualTo(200);
		assertThat(GATEWAY.requests()).singleElement().satisfies(request -> {
			assertThat(request.path()).isEqualTo("/demo/items");
			assertThat(request.authorization()).startsWith("Signature ");
		});

		DeveloperPortalVerifyCmd denied = new DeveloperPortalVerifyCmd();
		denied.setMethod("GET");
		denied.setPath("/internal/secret");
		assertThatThrownBy(() -> TenantContextHolder.callWith(principal.tenant(), () -> this.portal.verify(denied)))
			.isInstanceOf(ServiceException.class);
		assertThat(GATEWAY.requests()).hasSize(1);
	}

	@Test
	@DisplayName("百分号编码的内部路径在归一化后仍不对开发者暴露")
	void encodedInternalRouteShouldRemainHidden() throws Exception {
		long encodedId = IdGenerator.nextId();
		this.jdbcTemplate.update("""
			insert into apisix_openapi_routes
				(id, route_key, route_name, module, http_method, uri, upstream_nodes, acl_enabled,
				status, sync_status, version)
			values (?, 'encoded_internal', 'Encoded Internal', 'demo', 'GET', '/%69nternal/secret',
				'[{"host":"127.0.0.1","port":65500,"weight":1}]'::jsonb, true, 'ACTIVE', 'SYNCED', 0)
			""", encodedId);
		this.jdbcTemplate.update("insert into apisix_ak_custom_routes(bind_id, route_id) "
			+ "select id, ? from apisix_ak_custom_binds where app_key = ?", encodedId, APP_KEY);
		String target = "/openapi/developer/profile?case=encoded-route";
		Signed signed = signed("GET", target);
		DeveloperPrincipal principal = this.portal.authenticate(APP_KEY, "GET",
			target, signed.date(), signed.authorization());
		authenticate(principal);

		List<DeveloperPortalRouteVO> routes = TenantContextHolder.callWith(principal.tenant(),
			this.portal::routes);

		assertThat(routes).extracting(DeveloperPortalRouteVO::routeKey)
			.doesNotContain("encoded_internal");
	}

	private DeveloperPortalService secondPortal() {
		return new DeveloperPortalService(this.context.getBean(ApiKeyBindGateway.class),
			this.context.getBean(OpenApiRouteGateway.class), this.context.getBean(TenantGateway.class),
			this.context.getBean(UserGateway.class), this.cipher, this.context.getBean(ApisixGatewayPort.class),
			this.context.getBean(ApiKeyProperties.class), this.context.getBean(DeveloperPortalProperties.class),
			this.context.getBean(DeveloperPortalReplayGateway.class),
			this.context.getBeanProvider(Clock.class));
	}

	private void authenticate(DeveloperPrincipal principal) {
		SecurityContextHolder.getContext().setAuthentication(
			new UsernamePasswordAuthenticationToken(principal, null, List.of()));
	}

	private static Signed signed(String method, String path) throws Exception {
		return signed(method, path, ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.RFC_1123_DATE_TIME));
	}

	private static Signed signed(String method, String path, String date) throws Exception {
		String signingString = APP_KEY + "\n" + method + " " + path + "\ndate: " + date + "\n";
		Mac mac = Mac.getInstance("HmacSHA256");
		mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
		String signature = Base64.getEncoder()
			.encodeToString(mac.doFinal(signingString.getBytes(StandardCharsets.UTF_8)));
		String authorization = "Signature keyId=\"" + APP_KEY + "\",algorithm=\"hmac-sha256\","
			+ "headers=\"@request-target date\",signature=\"" + signature + "\"";
		return new Signed(date, authorization);
	}

	private static String temporaryKey() {
		byte[] bytes = new byte[32];
		java.security.SecureRandom random = new java.security.SecureRandom();
		random.nextBytes(bytes);
		return Base64.getEncoder().encodeToString(bytes);
	}

	private static String temporarySecret() {
		return "sk_" + java.util.UUID.randomUUID().toString().replace("-", "");
	}

	private record Signed(String date, String authorization) {
	}

	private static final class GatewayStub implements AutoCloseable {
		private final HttpServer server;
		private final List<Request> requests = new CopyOnWriteArrayList<>();

		private GatewayStub(HttpServer server) {
			this.server = server;
		}

		static GatewayStub start() {
			try {
				HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
				GatewayStub stub = new GatewayStub(server);
				server.createContext("/", exchange -> {
					stub.requests.add(new Request(exchange.getRequestURI().getPath(),
						exchange.getRequestHeaders().getFirst("Authorization")));
					byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
					exchange.getResponseHeaders().add("Content-Type", "application/json");
					exchange.sendResponseHeaders(200, body.length);
					exchange.getResponseBody().write(body);
					exchange.close();
				});
				server.start();
				return stub;
			}
			catch (Exception failure) {
				throw new IllegalStateException(failure);
			}
		}

		String url() {
			return "http://127.0.0.1:" + this.server.getAddress().getPort();
		}

		void clear() {
			this.requests.clear();
		}

		List<Request> requests() {
			return List.copyOf(this.requests);
		}

		@Override
		public void close() {
			this.server.stop(0);
		}

		private record Request(String path, String authorization) {
		}
	}
}
