package com.lucidx.ai.infrastructure.redis;

import java.util.List;
import java.util.Map;

import com.lucidx.ai.domain.gateway.RunTaskQueue;
import com.lucidx.ai.domain.run.RunTask;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.connection.stream.ByteRecord;
import org.springframework.data.redis.connection.RedisStreamCommands;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** At-least-once Redis Stream queue with consumer-group acknowledgement. */
@Component
public class RedisRunTaskQueue implements RunTaskQueue {
	private static final String STREAM = "lx:ai:runs:pending";

	private final StringRedisTemplate redis;
	private final RedisConnectionFactory connectionFactory;

	public RedisRunTaskQueue(StringRedisTemplate redis, RedisConnectionFactory connectionFactory) {
		this.redis = redis;
		this.connectionFactory = connectionFactory;
	}

	@Override
	public List<RunTask> claimStale(String group, String consumer, long minIdleMs, int count) {
		if (minIdleMs < 1 || count < 1 || count > 100) {
			throw new IllegalArgumentException("stale claim 参数不合法");
		}
		return this.redis.execute((RedisConnection connection) -> {
			try {
				var pending = connection.streamCommands().xPending(STREAM.getBytes(java.nio.charset.StandardCharsets.UTF_8),
					group, Range.<String>unbounded(), (long) count);
				var ids = pending.stream()
					.filter(item -> item.getElapsedTimeSinceLastDelivery().toMillis() >= minIdleMs)
					.map(item -> item.getId())
					.toArray(org.springframework.data.redis.connection.stream.RecordId[]::new);
				if (ids.length == 0) return List.of();
				var claimed = connection.streamCommands().xClaim(STREAM.getBytes(java.nio.charset.StandardCharsets.UTF_8),
					group, consumer, RedisStreamCommands.XClaimOptions.minIdleMs(minIdleMs).ids(ids));
				return claimed.stream().map(this::toTask).toList();
			}
			catch (RuntimeException failure) {
				if (isMissingGroup(failure)) return List.of();
				throw failure;
			}
		});
	}

	private RunTask toTask(ByteRecord record) {
		Map<String, String> values = new java.util.HashMap<>();
		record.getValue().forEach((key, value) -> values.put(new String(key, java.nio.charset.StandardCharsets.UTF_8),
			new String(value, java.nio.charset.StandardCharsets.UTF_8)));
		return new RunTask(record.getId().getValue(), values.get("runId"), values.get("payload"));
	}

	@Override
	public String enqueue(String runId, String payload) {
		if (runId == null || runId.isBlank() || payload == null || payload.length() > 1_000_000) {
			throw new IllegalArgumentException("运行任务不合法");
		}
		RecordId id = this.redis.opsForStream().add(MapRecord.create(STREAM,
			Map.of("runId", runId, "payload", payload)));
		return id.getValue();
	}

	@Override
	public List<RunTask> claim(String group, String consumer, int count) {
		if (group == null || group.isBlank() || consumer == null || consumer.isBlank() || count < 1 || count > 100) {
			throw new IllegalArgumentException("任务认领参数不合法");
		}
		try {
			this.redis.opsForStream().createGroup(STREAM, ReadOffset.from("0-0"), group);
		}
		catch (RuntimeException failure) {
			if (isMissingGroup(failure)) return List.of();
			if (!isBusyGroup(failure)) {
				throw failure;
			}
			// BUSYGROUP means the desired group already exists.
		}
		List<MapRecord<String, Object, Object>> records = this.redis.opsForStream().read(
			Consumer.from(group, consumer), StreamReadOptions.empty().count(count),
			StreamOffset.create(STREAM, ReadOffset.lastConsumed()));
		return records.stream().map(record -> new RunTask(record.getId().getValue(),
			String.valueOf(record.getValue().get("runId")), String.valueOf(record.getValue().get("payload")))).toList();
	}

	private static boolean isMissingGroup(RuntimeException failure) {
		Throwable current = failure;
		while (current != null) {
			String message = current.getMessage();
			if (message != null && message.contains("NOGROUP")) return true;
			current = current.getCause();
		}
		return false;
	}

	private static boolean isBusyGroup(RuntimeException failure) {
		Throwable current = failure;
		while (current != null) {
			String message = current.getMessage();
			if (message != null && message.contains("BUSYGROUP")) return true;
			current = current.getCause();
		}
		return false;
	}

	@Override
	public void acknowledge(String group, String taskId) {
		if (group == null || group.isBlank() || taskId == null || taskId.isBlank()) {
			throw new IllegalArgumentException("任务确认参数不合法");
		}
		this.redis.opsForStream().acknowledge(STREAM, group, taskId);
	}
}
