package com.lucidx.ai.infrastructure.redis;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.lucidx.ai.domain.gateway.RunEventStore;
import com.lucidx.ai.domain.run.RunEvent;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.RedisZSetCommands;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Redis Stream persistence for recoverable run events. */
@Component
public class RedisRunEventStore implements RunEventStore {
	private static final int MAX_EVENTS = 10_000;

	private final StringRedisTemplate redis;

	public RedisRunEventStore(StringRedisTemplate redis) {
		this.redis = redis;
	}

	public String append(RunEvent event) {
		String key = streamKey(event.runId());
		MapRecord<String, String, String> record = MapRecord.create(key, Map.of(
			"runId", event.runId(), "sequence", Long.toString(event.sequence()),
			"eventType", event.eventType(), "data", event.data()));
		RecordId id = this.redis.opsForStream().add(record);
		this.redis.opsForStream().trim(key, MAX_EVENTS);
		return id.getValue();
	}

	public List<RunEvent> readAfter(String runId, String lastEventId, int limit) {
		if (limit < 1 || limit > MAX_EVENTS) {
			throw new IllegalArgumentException("事件读取上限不合法");
		}
		String lower = lastEventId == null || lastEventId.isBlank() ? "0-0" : lastEventId;
		List<MapRecord<String, Object, Object>> records = this.redis.opsForStream()
			.range(streamKey(runId), Range.rightOpen(lower, "+"), RedisZSetCommands.Limit.limit().count(limit));
		List<RunEvent> events = new ArrayList<>();
		for (MapRecord<String, Object, Object> record : records) {
			if (lastEventId != null && !lastEventId.isBlank()
					&& record.getId().getValue().equals(lastEventId)) {
				continue;
			}
			Map<Object, Object> value = record.getValue();
			events.add(new RunEvent(record.getId().getValue(), String.valueOf(value.get("runId")),
				Long.parseLong(String.valueOf(value.get("sequence"))), String.valueOf(value.get("eventType")),
				String.valueOf(value.get("data"))));
		}
		return List.copyOf(events);
	}

	public static String streamKey(String runId) {
		if (runId == null || runId.isBlank() || runId.length() > 80 || !runId.matches("[A-Za-z0-9_-]+")) {
			throw new IllegalArgumentException("运行 ID 不合法");
		}
		return "lx:ai:run:" + runId + ":events";
	}
}
