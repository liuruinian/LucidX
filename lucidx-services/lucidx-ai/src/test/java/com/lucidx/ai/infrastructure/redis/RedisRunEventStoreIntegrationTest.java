package com.lucidx.ai.infrastructure.redis;

import com.lucidx.ai.domain.run.RunEvent;
import com.lucidx.test.support.container.LxRedisContainer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
class RedisRunEventStoreIntegrationTest {
	@Test
	void readAfterWhenLastEventIdIsPresentReturnsOnlyLaterEvents() {
		LettuceConnectionFactory connection = new LettuceConnectionFactory(LxRedisContainer.host(),
			LxRedisContainer.port());
		connection.afterPropertiesSet();
		StringRedisTemplate template = new StringRedisTemplate(connection);
		template.afterPropertiesSet();
		RedisRunEventStore store = new RedisRunEventStore(template);
		String runId = "run_" + System.nanoTime();
		String first = store.append(new RunEvent("", runId, 0, "meta", "{}"));
		store.append(new RunEvent("", runId, 1, "content.delta", "hello"));

		assertThat(store.readAfter(runId, first, 10)).extracting(RunEvent::eventType)
			.containsExactly("content.delta");
		connection.destroy();
	}
}
