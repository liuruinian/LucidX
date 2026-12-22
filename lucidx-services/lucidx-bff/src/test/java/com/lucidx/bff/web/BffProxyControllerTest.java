package com.lucidx.bff.web;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import com.lucidx.bff.auth.BffAuthService;
import com.lucidx.bff.auth.BffException;
import com.lucidx.bff.auth.BffRequestService;
import com.lucidx.bff.auth.BffSession;
import com.lucidx.bff.auth.BffSessionService;
import com.lucidx.bff.config.LxBffProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.HttpCookie;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpResponse;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.reactive.function.client.WebClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BffProxyControllerTest {

	@Test
	void getProxyShouldSendSessionBearerTokenInsteadOfBrowserAuthorization() throws IOException {
		AtomicReference<String> authorization = new AtomicReference<>();
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/system/tenant/page", exchange -> {
			authorization.set(exchange.getRequestHeaders().getFirst(HttpHeaders.AUTHORIZATION));
			byte[] body = "{\"code\":0}".getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add(HttpHeaders.CONTENT_TYPE, "application/json");
			exchange.sendResponseHeaders(200, body.length);
			try (OutputStream output = exchange.getResponseBody()) {
				output.write(body);
			}
		});
		server.start();

		try {
			LxBffProperties properties = new LxBffProperties();
			properties.getGateway().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
			BffSession session = new BffSession();
			session.setSessionId("session-id");
			session.setAccessToken("session-access-token");
			session.setCsrfToken("csrf-token");

			BffAuthService authService = mock(BffAuthService.class);
			BffAuthService.SessionHandle active = new BffAuthService.SessionHandle("session-id", session);
			when(authService.requireProxySession("session-id")).thenReturn(Mono.just(active));
			when(authService.refreshIfNeeded(active)).thenReturn(Mono.just(active));
			BffProxyController controller = new BffProxyController(
				authService,
				mock(BffSessionService.class),
				mock(BffRequestService.class),
				WebClient.create(),
				properties,
				JsonMapper.builder().build());

			MockServerWebExchange exchange = MockServerWebExchange.from(
				MockServerHttpRequest.get("/bff/api/system/tenant/page")
					.cookie(new HttpCookie("lx_session", "session-id"))
					.header(HttpHeaders.AUTHORIZATION, "Bearer browser-token"));

			controller.proxy(exchange).block(Duration.ofSeconds(5));
			MockServerHttpResponse response = exchange.getResponse();

			assertThat(response).isNotNull();
			assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
			assertThat(response.getBodyAsString().block(Duration.ofSeconds(5))).contains("code");
			assertThat(authorization.get()).isEqualTo("Bearer session-access-token");
		}
		finally {
			server.stop(0);
		}
	}

	@Test
	void unsafeProxyShouldRequireCsrfBeforeContactingUpstream() {
		LxBffProperties properties = new LxBffProperties();
		properties.getGateway().setBaseUrl("http://127.0.0.1:1");
		BffSession session = new BffSession();
		session.setSessionId("session-id");
		session.setAccessToken("session-access-token");
		session.setCsrfToken("csrf-token");

		BffAuthService authService = mock(BffAuthService.class);
		when(authService.requireProxySession("session-id"))
			.thenReturn(Mono.just(new BffAuthService.SessionHandle("session-id", session)));
		BffRequestService requestService = mock(BffRequestService.class);
		doThrow(new BffException(HttpStatus.FORBIDDEN, 403, "CSRF 校验失败"))
			.when(requestService).requireCsrf(any(), eq("csrf-token"));
		BffProxyController controller = new BffProxyController(
			authService,
			mock(BffSessionService.class),
			requestService,
			WebClient.create(),
			properties,
			JsonMapper.builder().build());
		MockServerWebExchange exchange = MockServerWebExchange.from(
			MockServerHttpRequest.post("/bff/api/system/tenant/page")
				.cookie(new HttpCookie("lx_session", "session-id")));

		assertThatThrownBy(() -> controller.proxy(exchange).block(Duration.ofSeconds(5)))
			.isInstanceOf(BffException.class)
			.extracting(error -> ((BffException) error).getStatus())
			.isEqualTo(HttpStatus.FORBIDDEN);
		verify(requestService).requireCsrf(any(), eq("csrf-token"));
		verify(authService, org.mockito.Mockito.never()).refreshIfNeeded(any(BffAuthService.SessionHandle.class));
	}

	@Test
	void proxyShouldRejectPathsOutsideTheWhitelist() {
		LxBffProperties properties = new LxBffProperties();
		BffSession session = new BffSession();
		session.setSessionId("session-id");
		session.setAccessToken("session-access-token");
		BffAuthService authService = mock(BffAuthService.class);
		BffAuthService.SessionHandle active = new BffAuthService.SessionHandle("session-id", session);
		when(authService.requireProxySession("session-id")).thenReturn(Mono.just(active));
		when(authService.refreshIfNeeded(active)).thenReturn(Mono.just(active));
		BffProxyController controller = new BffProxyController(
			authService,
			mock(BffSessionService.class),
			mock(BffRequestService.class),
			WebClient.create(),
			properties,
			JsonMapper.builder().build());
		MockServerWebExchange exchange = MockServerWebExchange.from(
			MockServerHttpRequest.get("/bff/api/internal/system")
				.cookie(new HttpCookie("lx_session", "session-id")));

		assertThatThrownBy(() -> controller.proxy(exchange).block(Duration.ofSeconds(5)))
			.isInstanceOf(BffException.class)
			.extracting(error -> ((BffException) error).getStatus())
			.isEqualTo(HttpStatus.NOT_FOUND);
	}
}
