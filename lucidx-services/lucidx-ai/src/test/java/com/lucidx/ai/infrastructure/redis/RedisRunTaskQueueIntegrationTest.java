package com.lucidx.ai.infrastructure.redis;

import com.lucidx.test.support.container.LxRedisContainer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
class RedisRunTaskQueueIntegrationTest {
	@Test
	void claimWhenStreamIsMissingReturnsEmptyInsteadOfNoGroup() {
		LettuceConnectionFactory connection = new LettuceConnectionFactory(LxRedisContainer.host(),
			LxRedisContainer.port());
		connection.afterPropertiesSet();
		StringRedisTemplate template = new StringRedisTemplate(connection);
		template.afterPropertiesSet();
		template.delete("lx:ai:runs:pending");
		RedisRunTaskQueue queue = new RedisRunTaskQueue(template, connection);

		assertThat(queue.claimStale("missing-stream-group", "worker-1", 1_000, 10)).isEmpty();
		assertThat(queue.claim("missing-stream-group", "worker-1", 10)).isEmpty();
		connection.destroy();
	}

	@Test
	void claimWhenTaskIsEnqueuedReturnsTaskAndAcknowledgementSucceeds() {
		LettuceConnectionFactory connection = new LettuceConnectionFactory(LxRedisContainer.host(),
			LxRedisContainer.port());
		connection.afterPropertiesSet();
		StringRedisTemplate template = new StringRedisTemplate(connection);
		template.afterPropertiesSet();
		RedisRunTaskQueue queue = new RedisRunTaskQueue(template, connection);
		String runId = "queue_" + System.nanoTime();
		queue.enqueue(runId, "{}");

		var tasks = queue.claim("ai-workers", "worker-1", 10);

		assertThat(tasks).singleElement().satisfies(task -> {
			assertThat(task.runId()).isEqualTo(runId);
			assertThat(task.payload()).isEqualTo("{}");
			queue.acknowledge("ai-workers", task.taskId());
		});
		assertThat(queue.claim("ai-workers", "worker-1", 10)).isEmpty();
		connection.destroy();
	}
}
