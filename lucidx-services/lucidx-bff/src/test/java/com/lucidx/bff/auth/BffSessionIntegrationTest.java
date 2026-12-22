package com.lucidx.bff.auth;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.lucidx.bff.config.LxBffProperties;
import com.lucidx.test.support.container.LxRedisCluster;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import org.springframework.data.redis.connection.DataType;
import org.springframework.data.redis.connection.RedisClusterConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BffSessionIntegrationTest {
	private static final Duration WAIT = Duration.ofSeconds(8);

	private static LettuceConnectionFactory connection;

	private static StringRedisTemplate redis;

	private static BffSessionService sessions;

	private final String id = BffTokens.randomToken();

	private final String key = "lucidx:bff:session:v2:{" + BffTokens.sha256(this.id) + "}";

	@BeforeAll
	static void connect() {
		RedisClusterConfiguration cluster = new RedisClusterConfiguration(List.of(LxRedisCluster.address()));
		connection = new LettuceConnectionFactory(cluster);
		connection.afterPropertiesSet();
		redis = new StringRedisTemplate(connection);
		sessions = new BffSessionService(
			new ReactiveStringRedisTemplate(connection),
			new LxBffProperties()
		);
	}

	@AfterAll
	static void close() {
		connection.destroy();
	}

	@AfterEach
	void clean() {
		redis.delete(List.of(this.key, this.key + ":lock"));
	}

	@Test
	void repeatedChecksDoNotRewriteTheSessionOrLoseProfileFields() {
		BffSession session = session();
		sessions.save(session).block(WAIT);

		List<BffSession> results = Flux.range(1, 100)
			.flatMap(index -> sessions.touch(this.id), 12)
			.collectList()
			.block(WAIT);

		assertThat(results).hasSize(100);
		for (BffSession result : results) {
			assertThat(result.getLastSeenAt()).isEqualTo(session.getLastSeenAt());
			assertThat(result.profile()).isEqualTo(session.profile());
			assertThat(result.getCsrfToken()).isEqualTo(session.getCsrfToken());
		}
		assertThat(redis.type(this.key)).isEqualTo(DataType.HASH);
		assertThat(redis.getExpire(this.key)).isBetween(1L, 1800L);
	}

	@Test
	void browserProjectionNeverReceivesOAuthCredentialsAndRejectsIncompleteSessions() {
		BffSession stored = session();
		sessions.save(stored).block(WAIT);

		RedisScript<List> script = org.springframework.data.redis.core.script.RedisScript.of(
			new org.springframework.core.io.ClassPathResource("redis/session-read.lua"), List.class);
		List<?> values = redis.execute(script, List.of(this.key), this.id, "1800000", "30000", "PROFILE");
		boolean exposed = values.contains(stored.getAccessToken()) || values.contains(stored.getRefreshToken());
		assertThat(exposed).isFalse();
		assertThat(values).hasSize(13);
		BffSession profile = sessions.profile(this.id).block(WAIT);
		assertThat(profile.profile()).isEqualTo(stored.profile());
		assertThat(profile.getCsrfToken()).isEqualTo(stored.getCsrfToken());
		assertThat(profile.getAccessToken() == null && profile.getRefreshToken() == null).isTrue();

		redis.opsForHash().delete(this.key, "access");
		assertThatThrownBy(() -> sessions.exists(this.id).block(WAIT))
			.isInstanceOf(BffException.class);
	}

	@Test
	void forwardingDoesNotTransferPermissionListsOrRefreshCredentials() {
		BffSession stored = session();
		sessions.save(stored).block(WAIT);
		RedisScript<?> script = RedisScript.of(
			new org.springframework.core.io.ClassPathResource("redis/session-read.lua"), List.class);
		Object raw = redis.execute(script, List.of(this.key), this.id, "1800000", "30000", "BEARER");
		assertThat(raw).isInstanceOf(List.class);
		List<?> values = (List<?>) raw;
		assertThat(values.size()).isEqualTo(15);
		assertThat(values.contains(stored.getAccessToken())).isTrue();
		assertThat(values.contains(stored.getRefreshToken())).isFalse();
		assertThat(values.get(5)).isEqualTo("");
		assertThat(values.get(6)).isEqualTo("");
		assertThat(values.get(8)).isEqualTo(stored.getCsrfToken());
		BffSession bearer = sessions.bearer(this.id).block(WAIT);
		assertThat(bearer.getUserId()).isEqualTo(stored.getUserId());
		assertThat(bearer.getTenantCode()).isEqualTo(stored.getTenantCode());
		assertThat(bearer.getSessionVersion()).isEqualTo(stored.getSessionVersion());
		assertThat(bearer.getPermissions()).isEmpty();
		assertThat(bearer.getRoles()).isEmpty();
		assertThat(bearer.getAccessExpiresAt()).isEqualTo(stored.getAccessExpiresAt());
		assertThat(bearer.getRefreshToken()).isNull();
		assertThat(sessions.profile(this.id).block(WAIT).profile()).isEqualTo(stored.profile());
		redis.opsForHash().delete(this.key, "roles");
		assertThatThrownBy(() -> sessions.bearer(this.id).block(WAIT)).isInstanceOf(BffException.class);
	}

	@Test
	void ordinaryReadsKeepRefreshCredentialsOffTheHotPath() {
		BffSession stored = session();
		sessions.save(stored).block(WAIT);

		BffSession proxy = sessions.touch(this.id).block(WAIT);
		assertThat(proxy.profile()).isEqualTo(stored.profile());
		assertThat(proxy.getAccessToken()).isEqualTo(stored.getAccessToken());
		boolean hasRefreshToken = proxy.getRefreshToken() != null;
		assertThat(hasRefreshToken).isFalse();

		BffSession full = sessions.load(this.id).block(WAIT);
		assertThat(full.getRefreshToken()).isEqualTo(stored.getRefreshToken());
		assertThat(full.getAccessToken()).isEqualTo(stored.getAccessToken());
		assertThat(full.getRefreshExpiresAt()).isEqualTo(stored.getRefreshExpiresAt());
		assertThat(full.getCreatedAt()).isEqualTo(stored.getCreatedAt());
	}

	@Test
	void readOnlyLoadDoesNotExtendExpiryAndConcurrentTouchesRenewOnlyOnce() {
		BffSession session = session();
		session.setLastSeenAt(Instant.now().minusSeconds(65).truncatedTo(ChronoUnit.MILLIS));
		session.setAbsoluteExpiresAt(Instant.now().plusSeconds(300));
		sessions.save(session).block(WAIT);

		assertThat(sessions.load(this.id).block(WAIT).getLastSeenAt()).isEqualTo(session.getLastSeenAt());
		List<Instant> lastSeen = Flux.range(1, 40)
			.flatMap(index -> sessions.touch(this.id))
			.map(BffSession::getLastSeenAt)
			.distinct()
			.collectList()
			.block(WAIT);

		assertThat(lastSeen).singleElement().satisfies(time -> assertThat(time).isAfter(session.getLastSeenAt()));
		assertThat(redis.getExpire(this.key)).isBetween(1L, 300L);
	}

	@Test
	void missingAndExpiredSessionsStayMissing() {
		BffSession session = session();
		session.setAbsoluteExpiresAt(Instant.EPOCH);

		assertThatThrownBy(() -> sessions.save(session).block(WAIT))
			.isInstanceOfSatisfying(BffException.class, failure -> {
				assertThat(failure.getCode()).isEqualTo(1005);
				assertThat(failure).hasCauseInstanceOf(IllegalStateException.class);
			});

		assertThat(sessions.touch(this.id).block(WAIT)).isNull();
		assertThat(sessions.touch("bad:{tag}").block(WAIT)).isNull();
		assertThat(sessions.exists(null).block(WAIT)).isFalse();
		assertThat(redis.hasKey(this.key)).isFalse();
	}

	@Test
	void refusesAnExpiredRefreshLeaseAndMakesRotationAtomicForBothCookies() {
		BffSession session = session();
		sessions.save(session).block(WAIT);
		assertThat(sessions.tryLock(this.id, "first").block(WAIT)).isTrue();
		assertThat(sessions.tryLock(this.id, "second").block(WAIT)).isFalse();

		String rotated = BffSessionId.rotate(this.id);
		session.setSessionId(rotated);
		assertThat(sessions.rotate(this.id, "second", session).block(WAIT)).isFalse();
		assertThat(sessions.unlock(this.id, "second").block(WAIT)).isFalse();
		assertThat(sessions.rotate(this.id, "first", session).block(WAIT)).isTrue();
		assertThat(sessions.rotate(this.id, "first", session).block(WAIT)).isFalse();

		assertThat(sessions.load(this.id).block(WAIT).getSessionId()).isEqualTo(rotated);
		assertThat(sessions.load(rotated).block(WAIT).getSessionId()).isEqualTo(rotated);
		assertThat(sessions.bearer(this.id).block(WAIT).getSessionId()).isEqualTo(rotated);
		assertThat(sessions.load(BffSessionId.rotate(this.id)).block(WAIT)).isNull();
		assertThat(sessions.unlock(this.id, "first").block(WAIT)).isTrue();
		redis.opsForHash().put(this.key, "aliasUntil", "0");
		assertThat(sessions.bearer(this.id).block(WAIT)).isNull();
		assertThat(sessions.load(this.id).block(WAIT)).isNull();

		sessions.delete(this.id).block(WAIT);
		assertThat(sessions.exists(rotated).block(WAIT)).isTrue();
		sessions.delete(rotated).block(WAIT);
		assertThat(sessions.exists(rotated).block(WAIT)).isFalse();
	}

	@Test
	void staleRefreshAndConcurrentTouchesCannotResurrectALoggedOutSession() {
		BffSession session = session();
		sessions.save(session).block(WAIT);
		assertThat(sessions.tryLock(this.id, "refresh").block(WAIT)).isTrue();

		Flux.merge(sessions.touch(this.id).then(), sessions.delete(this.id))
			.then()
			.block(WAIT);
		session.setSessionId(BffSessionId.rotate(this.id));

		assertThat(sessions.rotate(this.id, "refresh", session).block(WAIT)).isFalse();
		assertThat(sessions.load(this.id).block(WAIT)).isNull();
		assertThat(sessions.load(session.getSessionId()).block(WAIT)).isNull();
		assertThat(redis.hasKey(this.key)).isFalse();
	}

	@Test
	void refusesDuplicateCreationAndFailsClosedOnCorruptData() {
		BffSession session = session();
		sessions.save(session).block(WAIT);
		assertThatThrownBy(() -> sessions.save(session).block(WAIT)).isInstanceOf(BffException.class);

		redis.opsForHash().put(this.key, "version", "not-a-number");

		assertThatThrownBy(() -> sessions.touch(this.id).block(WAIT))
			.isInstanceOf(BffException.class)
			.hasMessageNotContaining(session.getAccessToken());
	}

	private BffSession session() {
		Instant now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
		BffSession session = new BffSession();
		session.setSessionId(this.id);
		session.setUserId("10");
		session.setTenantId("2");
		session.setTenantCode("fixture");
		session.setUsername("使用者");
		session.setIsolation("ROW");
		session.setRoles(List.of("财务,审核", "ops"));
		session.setPermissions(List.of("system:user:read", "system:role:*"));
		session.setSessionVersion(71);
		session.setAccessToken(BffTokens.randomToken());
		session.setRefreshToken(BffTokens.randomToken());
		session.setCreatedAt(now.minusSeconds(600));
		session.setLastSeenAt(now);
		session.setAccessExpiresAt(now.plusSeconds(3600));
		session.setRefreshExpiresAt(now.plusSeconds(10800));
		session.setAbsoluteExpiresAt(now.plusSeconds(7200));
		session.setCsrfToken(BffTokens.randomToken());
		return session;
	}
}
