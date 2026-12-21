package com.lucidx.auth.redis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.lucidx.auth.audit.ConditionalAuthorizationStore;

import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.util.StringUtils;

/**
 * SAS 按原始令牌反查授权时没有授权 ID。索引与记录固定在同一 Redis Cluster 槽以保证原子更新。
 * 读取时携带版本，后续换码、刷新、撤销及审计补偿均检查该版本，拒绝过期写入。
 */
public class RedisOAuth2AuthorizationService implements ConditionalAuthorizationStore {
	static final String REVISION = RedisOAuth2AuthorizationService.class.getName() + ".revision";

	private static final String PREFIX = "lucidx:oauth2:{authorization:v2}:";

	private static final int UUID_LENGTH = 36;

	private static final RedisScript<Long> WRITE = RedisScript.of(
		new ClassPathResource("redis/authorization-write.lua"),
		Long.class
	);

	private final StringRedisTemplate redis;

	private final AuthorizationCodec codec;

	public RedisOAuth2AuthorizationService(StringRedisTemplate redis, RegisteredClientRepository clients) {
		this.redis = redis;
		this.codec = new AuthorizationCodec(clients);
	}

	@Override
	public void save(OAuth2Authorization authorization) {
		write(authorization, revision(authorization));
	}

	@Override
	public Runnable saveWithCompensation(OAuth2Authorization next, OAuth2Authorization previous) {
		Version saved = write(next, revision(next));
		return () -> {
			if (previous == null) {
				delete(next.getId(), saved);
			}
			else {
				write(previous, saved);
			}
		};
	}

	@Override
	public void remove(OAuth2Authorization authorization) {
		Version expected = revision(authorization);
		if (expected == null) {
			OAuth2Authorization persisted = findById(authorization.getId());
			if (persisted == null) {
				return;
			}
			expected = revision(persisted);
			if (!expected.indexes().equals(indexes(tokens(authorization)))) {
				throw invalidGrant();
			}
		}
		delete(authorization.getId(), expected);
	}

	@Override
	public OAuth2Authorization findById(String id) {
		if (!StringUtils.hasText(id)) {
			return null;
		}
		String stored = redis.opsForValue().get(recordKey(id));
		if (stored == null) {
			return null;
		}
		if (stored.length() <= UUID_LENGTH || stored.charAt(UUID_LENGTH) != ':') {
			throw new IllegalStateException("授权记录缺少版本");
		}
		OAuth2Authorization authorization = codec.decode(stored.substring(UUID_LENGTH + 1));
		if (authorization == null) {
			return null;
		}
		if (!id.equals(authorization.getId())) {
			throw new IllegalStateException("授权记录标识不一致");
		}
		Version revision = new Version(id, stored.substring(0, UUID_LENGTH), indexes(tokens(authorization)));
		return OAuth2Authorization.from(authorization)
			.attribute(REVISION, revision)
			.build();
	}

	@Override
	public OAuth2Authorization findByToken(String token, OAuth2TokenType type) {
		if (!StringUtils.hasText(token)) {
			return null;
		}
		String id = redis.opsForValue().get(indexKey(token));
		OAuth2Authorization authorization = findById(id);
		if (authorization == null) {
			return null;
		}
		// 两次读取之间可能发生轮换。旧索引不能指向新令牌，也不能用其他类型的令牌完成兑换。
		OAuth2Authorization.Token<?> match = authorization.getToken(token);
		if (match == null || type != null && !type.getValue().equals(AuthorizationCodec.kind(match.getToken()))) {
			return null;
		}
		return authorization;
	}

	private Version write(OAuth2Authorization authorization, Version expected) {
		String id = authorization.getId();
		List<OAuth2Authorization.Token<?>> tokens = tokens(authorization);
		Version next = new Version(id, UUID.randomUUID().toString(), indexes(tokens));
		List<String> keys = keys(id, expected);
		keys.addAll(next.indexes());
		List<String> args = arguments(id, expected);
		args.add(next.revision() + ":" + codec.encode(authorization, tokens));

		List<Long> expirations = tokens.stream()
			.map(token -> expiresAt(token.getToken()))
			.toList();
		long deadline = expirations.stream().mapToLong(Long::longValue).max().orElseThrow();
		args.add(Long.toString(deadline));
		expirations.forEach(expiry -> args.add(expiry.toString()));
		execute(keys, args);
		return next;
	}

	private void delete(String id, Version expected) {
		List<String> args = arguments(id, expected);
		args.add("");
		args.add("0");
		execute(keys(id, expected), args);
	}

	private void execute(List<String> keys, List<String> arguments) {
		Long applied = redis.execute(WRITE, keys, arguments.toArray());
		if (!Long.valueOf(1).equals(applied)) {
			throw invalidGrant();
		}
	}

	private static List<String> keys(String id, Version expected) {
		List<String> keys = new ArrayList<String>();
		keys.add(recordKey(id));
		if (expected != null) {
			if (!id.equals(expected.id())) {
				throw invalidGrant();
			}
			keys.addAll(expected.indexes());
		}
		return keys;
	}

	private static List<String> arguments(String id, Version expected) {
		List<String> args = new ArrayList<String>();
		args.add(id);
		args.add(expected == null ? "" : expected.revision());
		args.add(expected == null ? "0" : Integer.toString(expected.indexes().size()));
		return args;
	}

	private static Version revision(OAuth2Authorization authorization) {
		return authorization.getAttribute(REVISION);
	}

	private static List<OAuth2Authorization.Token<?>> tokens(OAuth2Authorization authorization) {
		List<OAuth2Authorization.Token<?>> tokens = new ArrayList<>();
		tokens.add(authorization.getToken(OAuth2AuthorizationCode.class));
		tokens.add(authorization.getAccessToken());
		tokens.add(authorization.getRefreshToken());
		tokens.add(authorization.getToken(OidcIdToken.class));
		tokens.removeIf(Objects::isNull);
		if (tokens.isEmpty()) {
			throw invalidGrant();
		}
		return tokens;
	}

	private static List<String> indexes(List<OAuth2Authorization.Token<?>> tokens) {
		return tokens.stream()
			.map(token -> indexKey(token.getToken().getTokenValue()))
			.toList();
	}

	private static long expiresAt(OAuth2Token token) {
		Instant expiry = token.getExpiresAt();
		if (expiry == null) {
			// 没有截止时间的外部刷新凭证也不得形成永久索引。
			if (token.getIssuedAt() == null) {
				throw invalidGrant();
			}
			expiry = token.getIssuedAt().plus(Duration.ofDays(7));
		}
		return expiry.toEpochMilli();
	}

	private static String recordKey(String id) {
		return PREFIX + "record:" + digest(id);
	}

	private static String indexKey(String token) {
		return PREFIX + "index:" + digest(token);
	}

	private static String digest(String value) {
		try {
			byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(hash);
		}
		catch (NoSuchAlgorithmException failure) {
			throw new IllegalStateException("SHA-256 不可用", failure);
		}
	}

	private static OAuth2AuthenticationException invalidGrant() {
		return new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_GRANT);
	}

	private record Version(String id, String revision, List<String> indexes) {
	}
}
