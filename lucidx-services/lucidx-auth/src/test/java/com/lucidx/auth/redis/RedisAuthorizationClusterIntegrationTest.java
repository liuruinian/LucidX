package com.lucidx.auth.redis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.lucidx.auth.audit.AuditAuthorizationService;
import com.lucidx.auth.audit.AuthAuditService;
import com.lucidx.test.support.container.LxRedisCluster;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.springframework.data.redis.connection.RedisClusterConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

class RedisAuthorizationClusterIntegrationTest {
	private static final String PREFIX = "lucidx:oauth2:{authorization:v2}:";

	private static final RegisteredClient CLIENT = RegisteredClient.withId("code-client")
		.clientId("code-client")
		.clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
		.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
		.authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
		.redirectUri("https://client.example.org/callback")
		.scope("openid")
		.build();

	private static LettuceConnectionFactory connection;

	private static StringRedisTemplate redis;

	private static RedisOAuth2AuthorizationService service;

	private final String id = random();

	private final Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);

	private final OAuth2AuthorizationCode code =
		new OAuth2AuthorizationCode(random(), this.now, this.now.plusSeconds(120));

	@BeforeAll
	static void connect() {
		RedisClusterConfiguration cluster = new RedisClusterConfiguration(List.of(LxRedisCluster.address()));
		connection = new LettuceConnectionFactory(cluster);
		connection.afterPropertiesSet();
		redis = new StringRedisTemplate(connection);
		service = new RedisOAuth2AuthorizationService(redis, new InMemoryRegisteredClientRepository(CLIENT));
	}

	@AfterAll
	static void close() {
		connection.destroy();
	}

	@AfterEach
	void clean() {
		OAuth2Authorization remaining = service.findById(this.id);
		if (remaining != null) {
			service.remove(remaining);
		}
	}

	@Test
	void oidcRefreshRetainsClaimsAndInvalidationAcrossARealClusterRoundTrip() {
		service.save(pending());
		OAuth2Authorization issued = issue(service.findById(this.id));

		service.save(issued);

		OAuth2Authorization stored = service.findByToken(issued.getRefreshToken().getToken().getTokenValue(),
			OAuth2TokenType.REFRESH_TOKEN);
		OAuth2Authorization.Token<OidcIdToken> oidc = stored.getToken(OidcIdToken.class);
		assertThat(oidc).isNotNull();
		assertThat(oidc.getToken().getClaims())
			.containsEntry("auth_time", Date.from(this.now)).containsEntry("sub", "101");
		assertThat(oidc.getClaims()).containsEntry("sid", "sid-101");
		assertThat(stored.getAccessToken().getClaims()).containsEntry("nbf", this.now.minusSeconds(30));
		assertThat(stored.getAccessToken().isActive()).isTrue();
		assertThat(stored.getToken(OAuth2AuthorizationCode.class).isInvalidated()).isTrue();

		OAuth2Authorization revoked = OAuth2Authorization.from(stored)
			.invalidate(stored.getRefreshToken().getToken())
			.build();
		service.save(revoked);

		assertThat(service.findById(this.id).getRefreshToken().isActive()).isFalse();
		assertThat(service.findById(this.id).getAccessToken().isActive()).isFalse();
	}

	@Test
	void indexesContainOnlyDigestsAndExpireWithTheirOwnTokens() {
		OAuth2Authorization pending = pending();
		service.save(pending);
		String value = this.code.getTokenValue();
		String record = PREFIX + "record:" + digest(this.id);
		String index = PREFIX + "index:" + digest(value);

		assertThat(redis.hasKey("lucidx:oauth2:token:" + value)).isFalse();
		assertThat(redis.getExpire(record)).isBetween(1L, 120L);
		assertThat(redis.getExpire(index)).isBetween(1L, 120L);
		assertThat(service.findByToken(value, OAuth2TokenType.REFRESH_TOKEN)).isNull();
		assertThat(service.findByToken(value, new OAuth2TokenType("code"))).isNotNull();

		service.save(issue(service.findById(this.id)));

		assertThat(redis.getExpire(record)).isBetween(7100L, 7200L);
		assertThat(redis.getExpire(index)).isBetween(1L, 120L);
		service.remove(service.findById(this.id));

		assertThat(redis.hasKey(record)).isFalse();
		assertThat(redis.hasKey(index)).isFalse();
	}

	@Test
	void onlyOneParticipantCanSpendACodeOrRefreshTheSameRevision() throws Exception {
		service.save(pending());
		OAuth2Authorization first = service.findById(this.id);
		OAuth2Authorization second = service.findByToken(this.code.getTokenValue(), null);
		CyclicBarrier barrier = new CyclicBarrier(2);

		try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
			Future<Boolean> one = pool.submit(() -> attemptExchange(first, barrier));
			Future<Boolean> two = pool.submit(() -> attemptExchange(second, barrier));
			assertThat(List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS)))
				.containsExactlyInAnyOrder(true, false);
		}

		OAuth2Authorization current = service.findById(this.id);
		String old = current.getRefreshToken().getToken().getTokenValue();
		String next = random();
		OAuth2Authorization rotated = OAuth2Authorization.from(current)
			.refreshToken(new OAuth2RefreshToken(next, this.now, this.now.plusSeconds(3600)))
			.build();

		service.save(rotated);

		assertThat(redis.hasKey(PREFIX + "index:" + digest(old))).isFalse();
		assertThat(service.findByToken(old, null)).isNull();
		assertThat(service.findByToken(next, OAuth2TokenType.REFRESH_TOKEN)).isNotNull();
		assertThatThrownBy(() -> service.save(current)).isInstanceOf(OAuth2AuthenticationException.class);
		service.remove(service.findById(this.id));
		assertThatThrownBy(() -> service.save(rotated)).isInstanceOf(OAuth2AuthenticationException.class);
		assertThat(service.findById(this.id)).isNull();
	}

	@Test
	void failedAuditRestoresIssuanceButCannotUndoRevocation() {
		AuthAuditService audit = mock(AuthAuditService.class);
		AuditAuthorizationService decorated = new AuditAuthorizationService(service, audit);
		doThrow(new IllegalStateException("audit unavailable"))
			.when(audit).emit(any(), any(), any(), anyBoolean(), any());
		service.save(pending());
		OAuth2Authorization issued = issue(service.findById(this.id));

		assertThatThrownBy(() -> decorated.save(issued)).hasMessage("audit unavailable");
		assertThat(service.findById(this.id).getAccessToken()).isNull();

		service.save(issue(service.findById(this.id)));
		OAuth2Authorization stored = service.findById(this.id);
		OAuth2Authorization revoked = OAuth2Authorization.from(stored)
			.invalidate(stored.getRefreshToken().getToken())
			.build();

		assertThatThrownBy(() -> decorated.save(revoked)).hasMessage("audit unavailable");
		assertThat(service.findById(this.id).getRefreshToken().isActive()).isFalse();
	}

	@Test
	void rejectsIndexCollisionsWithoutRemovingTheExistingAuthorization() {
		service.save(pending());
		String otherId = random();
		OAuth2Authorization collision = OAuth2Authorization.from(pending()).id(otherId).build();

		assertThatThrownBy(() -> service.save(collision)).isInstanceOf(OAuth2AuthenticationException.class);

		assertThat(service.findByToken(this.code.getTokenValue(), null).getId()).isEqualTo(this.id);
		assertThat(service.findById(otherId)).isNull();
	}

	private boolean attemptExchange(OAuth2Authorization loaded, CyclicBarrier barrier) throws Exception {
		OAuth2Authorization issued = issue(loaded);
		barrier.await(5, TimeUnit.SECONDS);
		try {
			service.save(issued);
			return true;
		}
		catch (OAuth2AuthenticationException invalid) {
			assertThat(invalid.getError().getErrorCode()).isEqualTo(OAuth2ErrorCodes.INVALID_GRANT);
			return false;
		}
	}

	private OAuth2Authorization pending() {
		return OAuth2Authorization.withRegisteredClient(CLIENT)
			.id(this.id)
			.principalName("101")
			.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
			.authorizedScopes(Set.of("openid"))
			.token(this.code)
			.build();
	}

	private OAuth2Authorization issue(OAuth2Authorization original) {
		Map<String, Object> claims = Map.<String, Object>of("sub", "101", "auth_time",
				Date.from(this.now), "sid", "sid-101");
		OidcIdToken oidc = new OidcIdToken(random(), this.now, this.now.plusSeconds(300), claims);
		OAuth2AccessToken access = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER,
			random(), this.now, this.now.plusSeconds(3600));

		return OAuth2Authorization.from(original)
			.invalidate(original.getToken(OAuth2AuthorizationCode.class).getToken())
			.token(oidc, metadata -> metadata.put(OAuth2Authorization.Token.CLAIMS_METADATA_NAME, claims))
			.token(access, metadata -> metadata.put(
				OAuth2Authorization.Token.CLAIMS_METADATA_NAME, Map.of("nbf", this.now.minusSeconds(30))
			))
			.refreshToken(new OAuth2RefreshToken(random(), this.now, this.now.plusSeconds(7200)))
			.build();
	}

	private static String random() {
		return UUID.randomUUID().toString();
	}

	private static String digest(String value) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash);
		}
		catch (NoSuchAlgorithmException impossible) {
			throw new IllegalStateException(impossible);
		}
	}
}
