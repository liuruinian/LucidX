package com.lucidx.bff.auth;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

import com.lucidx.bff.auth.BffSessionHash.Projection;
import com.lucidx.bff.config.LxBffProperties;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.jspecify.annotations.Nullable;
import reactor.core.publisher.Mono;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class BffSessionService implements MeterBinder {
	private static final RedisScript<?> READ = sessionScript(
		new ClassPathResource("redis/session-read.lua"), List.class);

	private static final RedisScript<Long> WRITE = sessionScript(
		new ClassPathResource("redis/session-write.lua"), Long.class);

	private static final RedisScript<Long> DELETE = sessionScript(
		new ClassPathResource("redis/session-delete.lua"), Long.class);

	private static final RedisScript<Long> UNLOCK = RedisScript.of("""
		if redis.call('get', KEYS[1]) == ARGV[1] then
			return redis.call('del', KEYS[1])
		end
		return 0
		""", Long.class);

	private static final Duration LOCK_TTL = Duration.ofSeconds(10);

	private final ReactiveStringRedisTemplate redis;

	private final String idleMillis;

	private final String renewalMillis;

	private final LongAdder reads = new LongAdder();

	private final LongAdder renewals = new LongAdder();

	private final LongAdder writes = new LongAdder();

	private final LongAdder failures = new LongAdder();

	public BffSessionService(ReactiveStringRedisTemplate redis, LxBffProperties properties) {
		this.redis = redis;
		long idle = properties.getIdleTimeout().toMillis();
		long interval = properties.getRenewalInterval().toMillis();
		if (idle < 1000 || interval < 1 || properties.getAbsoluteTimeout().toMillis() < 1000) {
			throw new IllegalArgumentException("会话期限或续期间隔无效");
		}
		this.idleMillis = Long.toString(idle);
		this.renewalMillis = Long.toString(Math.min(interval, idle / 10));
	}

	static <T> RedisScript<T> sessionScript(Resource source, Class<T> type) {
		// 脚本随 JAR 版本固定。避免响应式请求在脚本锁内反复访问 JAR 的文件时间。
		try {
			return RedisScript.of(source.getContentAsString(StandardCharsets.UTF_8), type);
		}
		catch (IOException failure) {
			throw new UncheckedIOException("无法读取内置会话脚本", failure);
		}
	}

	@Override
	public void bindTo(MeterRegistry registry) {
		Map<String, LongAdder> counts = Map.of("read", this.reads, "renew", this.renewals,
			"write", this.writes, "error", this.failures);
		counts.forEach((operation, count) -> FunctionCounter.builder("lucidx.bff.session.operations",
				count, LongAdder::sum)
			.tag("operation", operation)
			.register(registry));
	}

	public Mono<BffSession> load(@Nullable String sessionId) {
		return read(sessionId, "0", Projection.FULL);
	}

	public Mono<BffSession> touch(@Nullable String sessionId) {
		return read(sessionId, this.renewalMillis, Projection.PROXY);
	}

	public Mono<Boolean> exists(@Nullable String sessionId) {
		return read(sessionId, "0", Projection.PROFILE).hasElement();
	}

	Mono<BffSession> bearer(@Nullable String sessionId) {
		return read(sessionId, this.renewalMillis, Projection.BEARER);
	}

	Mono<BffSession> profile(@Nullable String sessionId) {
		return read(sessionId, this.renewalMillis, Projection.PROFILE);
	}

	private Mono<BffSession> read(@Nullable String sessionId, String interval,
			Projection projection) {
		if (!BffSessionId.valid(sessionId)) {
			return Mono.empty();
		}
		String key = BffSessionId.key(sessionId);
		return this.redis.execute(READ, List.of(key),
				List.of(sessionId, this.idleMillis, interval, projection.name()))
			.single()
			.doOnNext(values -> this.reads.increment())
			.map(BffSessionService::fields)
			.filter(values -> !values.isEmpty())
			.map(values -> BffSessionHash.read(values, projection))
			.map(session -> {
				if (!key.equals(BffSessionId.key(session.getSessionId()))) {
					throw new IllegalStateException("会话分片不一致");
				}
				if (session.isRenewed()) {
					this.renewals.increment();
				}
				return session;
			})
			.onErrorMap(this::storageError);
	}

	private static List<?> fields(Object result) {
		if (result instanceof List<?> values) {
			return values;
		}
		throw new IllegalStateException("Redis 会话响应格式异常");
	}

	public Mono<Void> save(BffSession session) {
		return write("", "", session)
			.flatMap(result -> {
				if (result == 1) {
					return Mono.empty();
				}
				String reason = result < 0 ? "会话编号已存在" : "会话已过期";
				return Mono.error(storageError(new IllegalStateException(reason)));
			});
	}

	public Mono<Boolean> rotate(String oldId, String lockToken, BffSession session) {
		String nextId = session.getSessionId();
		if (oldId.equals(nextId) || !BffSessionId.key(oldId).equals(BffSessionId.key(nextId))) {
			return Mono.error(new IllegalArgumentException("会话轮换必须保留原有分片并生成新编号"));
		}
		return write(oldId, lockToken, session).map(result -> result == 1);
	}

	private Mono<Long> write(String oldId, String lockToken, BffSession session) {
		return Mono.defer(() -> {
			List<String> arguments = new ArrayList<>();
			arguments.add(oldId);
			arguments.add(lockToken);
			arguments.add(this.idleMillis);
			arguments.add(Long.toString(session.getLastSeenAt().toEpochMilli()));
			arguments.add(Long.toString(session.getAbsoluteExpiresAt().toEpochMilli()));
			arguments.addAll(BffSessionHash.fields(session));

			return this.redis.execute(WRITE, keys(session.getSessionId()), arguments)
				.single()
				.doOnNext(result -> {
					if (result == 1) {
						this.writes.increment();
					}
				});
		}).onErrorMap(this::storageError);
	}

	public Mono<Void> delete(@Nullable String sessionId) {
		return delete(sessionId, "");
	}

	Mono<Void> delete(@Nullable String sessionId, String lockToken) {
		if (!BffSessionId.valid(sessionId)) {
			return Mono.empty();
		}
		return this.redis.execute(DELETE, keys(sessionId), List.of(sessionId, lockToken))
			.then()
			.onErrorMap(this::storageError);
	}

	public Mono<Boolean> tryLock(String sessionId, String lockToken) {
		return this.redis.opsForValue()
			.setIfAbsent(BffSessionId.key(sessionId) + ":lock", lockToken, LOCK_TTL)
			.onErrorMap(this::storageError);
	}

	public Mono<Boolean> unlock(String sessionId, String lockToken) {
		return this.redis.execute(UNLOCK, List.of(BffSessionId.key(sessionId) + ":lock"), lockToken)
			.single()
			.map(result -> result == 1L)
			.onErrorMap(this::storageError);
	}

	private static List<String> keys(String sessionId) {
		String key = BffSessionId.key(sessionId);
		return List.of(key, key + ":lock");
	}

	private BffException storageError(Throwable error) {
		this.failures.increment();
		return new BffException(HttpStatus.SERVICE_UNAVAILABLE, 1005,
			"会话存储暂不可用，请稍后重试", error);
	}
}
