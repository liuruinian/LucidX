package com.lucidx.common.audit.redis;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.audit.property.AuditProperties;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import org.springframework.data.redis.core.ReactiveStringRedisTemplate;

/** 发送源始终保留原消息。租约只控制当前一轮读取和结算，不作为事件去重凭证。 */
public class ReactiveAuditQueue {
	private static final Duration LEASE_TIME = Duration.ofSeconds(15);

	private final ReactiveStringRedisTemplate redis;

	private final AuditProperties properties;

	public ReactiveAuditQueue(ReactiveStringRedisTemplate redis, AuditProperties properties) {
		this.redis = redis;
		this.properties = properties;
	}

	public Mono<Void> append(AuditEvent event) {
		return Mono.defer(() -> {
			AuditRedisScripts.validate(this.properties, event);
			List<String> keys = List.of(key(), key() + ":dead");
			List<String> arguments = List.of(AuditJson.encode(event), String.valueOf(this.properties.getMaxPending()));
			return this.redis.execute(AuditRedisScripts.APPEND, keys, arguments)
				.singleOrEmpty()
				.switchIfEmpty(Mono.error(AuditRedisScripts.unavailable()))
				.then();
		});
	}

	public Flux<Pending> pending() {
		return read("")
			.map(record -> new Pending(record.id(), AuditJson.decode(record.payload())));
	}

	Mono<Depth> depth() {
		Mono<Long> pending = this.redis.opsForStream().size(key());
		Mono<Long> dead = this.redis.opsForStream().size(key() + ":dead");
		return Mono.zip(pending, dead, Depth::new);
	}

	record Depth(long pending, long dead) {
	}

	Mono<String> acquire() {
		List<String> keys = List.of(key() + ":lease", key() + ":epoch");
		List<String> arguments = List.of(UUID.randomUUID().toString(), String.valueOf(LEASE_TIME.toMillis()));
		return this.redis.execute(AuditRedisScripts.ACQUIRE, keys, arguments)
			.singleOrEmpty();
	}

	Mono<Void> release(String lease) {
		return this.redis.execute(AuditRedisScripts.RELEASE, List.of(key() + ":lease"), List.of(lease))
			.then();
	}

	Flux<Entry> read(String lease) {
		List<String> keys = List.of(key(), key() + ":lease");
		List<String> arguments = List.of(lease, String.valueOf(this.properties.getBatchSize()));
		return this.redis.execute(AuditRedisScripts.PENDING, keys, arguments)
			.next()
			.flatMapMany(values -> {
				List<Entry> result = new ArrayList<>();
				for (int index = 0; index < values.size(); index += 2) {
					result.add(new Entry(text(values.get(index)), text(values.get(index + 1))));
				}
				return Flux.fromIterable(result);
			});
	}

	Mono<Long> settle(String lease, Map<String, Result> decisions) {
		List<String> keys = List.of(key(), key() + ":lease", key() + ":attempts", key() + ":dead");
		List<String> arguments = new ArrayList<>(List.of(lease, String.valueOf(this.properties.getMaxAttempts())));
		decisions.forEach((id, decision) -> {
			arguments.add(id);
			arguments.add(decision.name());
		});
		return this.redis.execute(AuditRedisScripts.SETTLE, keys, arguments)
			.single()
			.map(moved -> {
				if (moved < 0) {
					throw new IllegalStateException("审计租约已过期，禁止确认或删除消息");
				}
				return moved;
			});
	}

	public Mono<Boolean> replayDead(String streamId) {
		if (streamId == null || !streamId.matches("[0-9]{1,20}-[0-9]{1,20}")) {
			throw new IllegalArgumentException("无效的审计死信流 ID");
		}
		return this.redis.execute(AuditRedisScripts.REPLAY, List.of(key(), key() + ":dead"), List.of(streamId))
			.single()
			.map(count -> count == 1);
	}

	public String key() {
		return AuditRedisScripts.key(source());
	}

	AuditEvent.Source source() {
		return this.properties.getSource();
	}

	private String text(Object value) {
		return value instanceof byte[] bytes ? new String(bytes, StandardCharsets.UTF_8) : String.valueOf(value);
	}

	enum Result {
		ACK,
		RETRY,
		INVALID
	}

	record Entry(String id, String payload) {
	}

	public record Pending(String id, AuditEvent event) {
	}
}
