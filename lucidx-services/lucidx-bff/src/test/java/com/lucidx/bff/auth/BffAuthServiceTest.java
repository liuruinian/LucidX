package com.lucidx.bff.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.lucidx.bff.config.LxBffProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.reactive.function.client.WebClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("BFF 认证编排")
class BffAuthServiceTest {

	private BffAuthClient authClient;
	private BffSessionService sessionService;
	private BffLoginTransactionStore transactionStore;
	private ReactiveJwtDecoder jwtDecoder;
	private BffAuthService service;
	private BffAuditLogger auditLogger;
	private LxBffProperties properties;

	@BeforeEach
	void setUp() {
		this.authClient = mock(BffAuthClient.class);
		this.sessionService = mock(BffSessionService.class);
		this.transactionStore = mock(BffLoginTransactionStore.class);
		this.jwtDecoder = mock(ReactiveJwtDecoder.class);
		this.properties = new LxBffProperties();
		this.properties.setIdleTimeout(Duration.ofMinutes(30));
		this.properties.setAbsoluteTimeout(Duration.ofHours(12));
		this.properties.getAuth().setClientId("lucidx-bff");
		this.properties.getAuth().setClientSecret("bff-secret");
		this.properties.getAuth().setRedirectUri("http://localhost:3001/bff/callback");
		this.properties.getAuth().setScope("openid profile api");
		this.auditLogger = mock(BffAuditLogger.class);
		when(this.auditLogger.persist(any(), any(), any(), any(), any(), any(), any(), any(), any()))
			.thenReturn(Mono.empty());
		this.service = new BffAuthService(this.authClient, this.sessionService, this.transactionStore, this.jwtDecoder,
			mock(WebClient.class), this.properties, this.auditLogger);
	}

	@Test
	@DisplayName("OIDC 回调：用上游身份换取本地授权码，并以新 PKCE 换取令牌建立会话")
	void finishOidcShouldExchangeCodeAndCreateSession() {
		BffLoginTransactionStore.OidcTransaction tx = new BffLoginTransactionStore.OidcTransaction("platform",
				"up-state", "up-nonce", "up-verifier");
		ArgumentCaptor<BffDtos.OidcCallback> callbackCaptor = org.mockito.ArgumentCaptor
				.forClass(BffDtos.OidcCallback.class);
		ArgumentCaptor<String> verifierCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
		when(this.authClient.oidcCallback(callbackCaptor.capture())).thenReturn(Mono.just(
			new BffDtos.SasAuthorizationCodeResponse("local-code",
				this.properties.getAuth().getRedirectUri(), "alice")));
		when(this.authClient.exchangeCode(org.mockito.ArgumentMatchers.eq("local-code"), verifierCaptor.capture()))
			.thenReturn(Mono.just(tokens()));
		when(this.jwtDecoder.decode(anyString())).thenReturn(Mono.just(jwt()));
		when(this.sessionService.save(any())).thenReturn(Mono.empty());

		StepVerifier.create(this.service.finishOidc(tx, "up-code"))
			.assertNext(result -> {
				assertThat(result.sessionId()).hasSize(43);
				assertThat(result.session().getCsrfToken()).hasSize(43);
				assertThat(result.session().getUsername()).isEqualTo("alice");
				assertThat(result.session().profile().username()).isEqualTo("alice");
				assertThat(result.session().getAccessToken()).isEqualTo("access-token");
			})
			.verifyComplete();

		BffDtos.OidcCallback callback = callbackCaptor.getValue();
		String verifier = verifierCaptor.getValue();
		assertThat(callback.code()).isEqualTo("up-code");
		assertThat(callback.verifier()).isEqualTo("up-verifier");
		assertThat(callback.nonce()).isEqualTo("up-nonce");
		BffDtos.SasAuthorizationCodeRequest local = callback.local();
		assertThat(local.tenantCode()).isEqualTo("platform");
		assertThat(local.username()).isNull();
		assertThat(local.password()).isNull();
		assertThat(local.clientId()).isEqualTo("lucidx-bff");
		assertThat(local.clientSecret()).isEqualTo("bff-secret");
		assertThat(local.redirectUri()).isEqualTo("http://localhost:3001/bff/callback");
		assertThat(local.scope()).isEqualTo("openid profile api");
		assertThat(local.state()).hasSize(43).isNotEqualTo(tx.state());
		assertThat(local.nonce()).hasSize(43).isNotEqualTo(tx.nonce());
		assertThat(local.codeChallengeMethod()).isEqualTo("S256");
		assertThat(local.codeChallenge()).hasSize(43).isEqualTo(BffTokens.codeChallenge(verifier));
		verify(this.sessionService).save(any());
	}

	@Test
	@DisplayName("OIDC 未绑定身份或上游失败：不换取本地令牌、不建立会话")
	void finishOidcFailureShouldNotOpenSession() {
		BffLoginTransactionStore.OidcTransaction tx = new BffLoginTransactionStore.OidcTransaction("platform",
				"up-state", "up-nonce", "up-verifier");
		when(this.authClient.oidcCallback(any())).thenReturn(Mono.error(
			new BffException(HttpStatus.UNAUTHORIZED, 401, "企业身份未绑定或用户不可用")));

		StepVerifier.create(this.service.finishOidc(tx, "up-code"))
			.expectErrorSatisfies(error -> {
				assertThat(error).isInstanceOf(BffException.class);
				assertThat(((BffException) error).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
				assertThat(((BffException) error).getMessage()).isEqualTo("企业身份未绑定或用户不可用");
			})
			.verify();

		verify(this.authClient, never()).exchangeCode(anyString(), anyString());
		verify(this.sessionService, never()).save(any());
	}

	@Test
	void shouldCompletePkceLoginAndCreateServerSideSession() {
		when(this.transactionStore.save(anyString(), anyString(), anyString(), anyString(), anyString()))
			.thenReturn(Mono.empty());
		when(this.transactionStore.delete(anyString())).thenReturn(Mono.empty());
		when(this.authClient.issueCode(any())).thenReturn(Mono.just(
			new BffDtos.SasAuthorizationCodeResponse("code-1", this.properties.getAuth().getRedirectUri(), "alice")));
		when(this.authClient.exchangeCode(anyString(), anyString())).thenReturn(Mono.just(tokens()));
		when(this.jwtDecoder.decode(anyString())).thenReturn(Mono.just(jwt()));
		when(this.sessionService.save(any())).thenReturn(Mono.empty());

		StepVerifier.create(this.service.login(new BffDtos.LoginRequest("platform", "admin", "Passw0rd!", true)))
			.assertNext(result -> {
				assertThat(result.sessionId()).hasSize(43);
				assertThat(result.session().getCsrfToken()).hasSize(43);
				assertThat(result.session().getAccessToken()).isEqualTo("access-token");
				assertThat(result.session().getRefreshToken()).isEqualTo("refresh-token");
				assertThat(result.session().profile().username()).isEqualTo("admin");
				assertThat(result.session().profile().permissions()).containsExactly("*");
			})
			.verifyComplete();
		verify(this.sessionService).save(any());
	}

	@Test
	void proxyUsesNarrowSessionAndChecksExpiryEvenBeforeRefresh() {
		BffSession expired = session(Instant.now().minus(Duration.ofMinutes(31)));
		when(this.sessionService.bearer("session-1")).thenReturn(Mono.just(expired)).thenReturn(Mono.empty());
		for (int attempt = 0; attempt < 2; attempt++) {
			StepVerifier.create(this.service.requireProxySession("session-1"))
				.expectErrorSatisfies(error -> assertThat(((BffException) error).isSessionExpired()).isTrue())
				.verify();
		}
		verifyNoInteractions(this.authClient);
	}

	@Test
	void shouldRejectExpiredSession() {
		BffSession session = session(Instant.now().minus(Duration.ofMinutes(31)));
		when(this.sessionService.touch("session-1")).thenReturn(Mono.just(session));

		StepVerifier.create(this.service.requireSession("session-1"))
			.expectErrorSatisfies(error -> {
				assertThat(error).isInstanceOf(BffException.class);
				assertThat(((BffException) error).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
				assertThat(((BffException) error).isSessionExpired()).isTrue();
			})
			.verify();
	}

	@Test
	void shouldNotRefreshWhenAccessTokenStillValid() {
		BffSession session = session(Instant.now());
		when(this.sessionService.touch("session-1")).thenReturn(Mono.just(session));

		StepVerifier.create(this.service.refreshIfNeeded("session-1"))
			.assertNext(handle -> assertThat(handle.session().getAccessToken()).isEqualTo("access-token"))
			.verifyComplete();
		verify(this.authClient, never()).refresh(anyString());
	}

	@Test
	void shouldDeleteSessionWhenRefreshFails() {
		BffSession session = session(Instant.now());
		session.setAccessExpiresAt(Instant.now().plus(Duration.ofSeconds(30)));
		when(this.sessionService.touch("session-1")).thenReturn(Mono.just(session));
		when(this.sessionService.tryLock(anyString(), anyString())).thenReturn(Mono.just(true));
		when(this.sessionService.load("session-1")).thenReturn(Mono.just(session));
		when(this.sessionService.delete(eq("session-1"), anyString())).thenReturn(Mono.empty());
		when(this.sessionService.unlock(anyString(), anyString())).thenReturn(Mono.empty());
		when(this.authClient.refresh("refresh-token"))
			.thenReturn(Mono.error(new BffException(HttpStatus.UNAUTHORIZED, 401, "会话已失效", null, true)));

		StepVerifier.create(this.service.refreshIfNeeded("session-1"))
			.expectErrorSatisfies(error -> assertThat(error).isInstanceOf(BffException.class))
			.verify();

		verify(this.sessionService).delete(eq("session-1"), anyString());
		verify(this.sessionService).unlock(eq("session-1"), anyString());
	}

	@Test
	void rotationRequiresOwnershipAndPublishesTheCanonicalId() {
		String id = BffTokens.randomToken();
		BffSession session = session(Instant.now());
		session.setSessionId(id);
		session.setAccessExpiresAt(Instant.now());
		when(this.sessionService.touch(id)).thenReturn(Mono.just(session));
		when(this.sessionService.tryLock(eq(id), anyString())).thenReturn(Mono.just(true));
		when(this.sessionService.load(id)).thenReturn(Mono.just(session));
		when(this.sessionService.rotate(eq(id), anyString(), any())).thenReturn(Mono.just(true));
		when(this.sessionService.unlock(eq(id), anyString())).thenReturn(Mono.just(true));
		when(this.authClient.refresh("refresh-token")).thenReturn(Mono.just(tokens()));
		when(this.jwtDecoder.decode(anyString())).thenReturn(Mono.just(jwt()));

		StepVerifier.create(this.service.refreshIfNeeded(id))
			.assertNext(handle -> {
				assertThat(handle.sessionId()).isEqualTo(handle.session().getSessionId()).isNotEqualTo(id);
				assertThat(handle.session().getCsrfToken()).isNotEqualTo("csrf");
			})
			.verifyComplete();

		verify(this.sessionService).rotate(eq(id), anyString(), any());
		verify(this.sessionService, never()).save(any());
		verify(this.sessionService).unlock(eq(id), anyString());
	}

	@Test
	void cancellingRefreshStillReleasesTheLease() {
		String id = BffTokens.randomToken();
		BffSession session = session(Instant.now());
		session.setSessionId(id);
		session.setAccessExpiresAt(Instant.now());
		when(this.sessionService.touch(id)).thenReturn(Mono.just(session));
		when(this.sessionService.tryLock(eq(id), anyString())).thenReturn(Mono.just(true));
		when(this.sessionService.load(id)).thenReturn(Mono.just(session));
		when(this.sessionService.unlock(eq(id), anyString())).thenReturn(Mono.just(true));
		when(this.authClient.refresh(anyString())).thenReturn(Mono.never());

		Disposable subscription = this.service.refreshIfNeeded(id).subscribe();
		subscription.dispose();

		verify(this.sessionService).unlock(eq(id), anyString());
	}

	@Test
	void missingSessionDuringAnotherRefreshFailsClosed() {
		BffSession session = session(Instant.now());
		session.setAccessExpiresAt(Instant.now());
		when(this.sessionService.touch("session-1")).thenReturn(Mono.just(session));
		when(this.sessionService.tryLock(anyString(), anyString())).thenReturn(Mono.just(false));
		when(this.sessionService.load("session-1")).thenReturn(Mono.empty());

		StepVerifier.create(this.service.refreshIfNeeded("session-1"))
			.expectErrorSatisfies(error -> assertThat(error).isInstanceOf(BffException.class))
			.verify();

		verifyNoInteractions(this.authClient);
	}

	private BffDtos.TokenResponse tokens() {
		return new BffDtos.TokenResponse("access-token", "refresh-token", 7200, "openid profile api", null);
	}

	private Jwt jwt() {
		Instant now = Instant.now();
		return Jwt.withTokenValue("access-token")
			.header("alg", "RS256")
			.subject("1001")
			.issuedAt(now)
			.expiresAt(now.plus(Duration.ofHours(2)))
			.claim("tenant_id", 1L)
			.claim("tenant_code", "platform")
			.claim("isolation", "ROW")
			.claim("permissions", List.of("*"))
			.claim("roles", List.of("ROLE_ADMIN"))
			.claim("tsv", 0L)
			.build();
	}

	private BffSession session(Instant lastSeen) {
		BffSession session = new BffSession();
		session.setSessionId("session-1");
		session.setUserId("1001");
		session.setUsername("admin");
		session.setTenantId("1");
		session.setTenantCode("platform");
		session.setIsolation("ROW");
		session.setPermissions(List.of("*"));
		session.setRoles(List.of("ROLE_ADMIN"));
		session.setAccessToken("access-token");
		session.setRefreshToken("refresh-token");
		session.setAccessExpiresAt(Instant.now().plus(Duration.ofHours(2)));
		session.setCreatedAt(lastSeen);
		session.setLastSeenAt(lastSeen);
		session.setAbsoluteExpiresAt(lastSeen.plus(Duration.ofHours(12)));
		session.setCsrfToken("csrf");
		return session;
	}
}
