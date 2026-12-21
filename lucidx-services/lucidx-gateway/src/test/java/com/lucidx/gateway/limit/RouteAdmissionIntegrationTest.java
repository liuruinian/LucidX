package com.lucidx.gateway.limit;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import com.lucidx.test.support.container.LxRedisCluster;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import org.springframework.data.redis.connection.RedisClusterConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;

class RouteAdmissionIntegrationTest {
	@Test
	void sharedRateLimitIsAtomicAndKeysExpireInCluster() {
		LettuceConnectionFactory client = new LettuceConnectionFactory(
				new RedisClusterConfiguration(List.of(LxRedisCluster.address())));
		client.afterPropertiesSet();
		try {
			ReactiveStringRedisTemplate redis = new ReactiveStringRedisTemplate(client);
			RedisRouteQuota one = new RedisRouteQuota(redis);
			RedisRouteQuota two = new RedisRouteQuota(new ReactiveStringRedisTemplate(client));
			String route = UUID.randomUUID().toString();
			// 预热脚本加载，断言跨实例共享突发额度，另一路由与另一身份分别计数。
			assertThat(one.acquire(route, "warm", 1, 4).block()).isTrue();
			Long accepted = Flux.range(0, 32)
				.flatMap(index -> (index % 2 == 0 ? one : two).acquire(route, "id", 1, 4), 16)
				.filter(Boolean.TRUE::equals)
				.count()
				.block(Duration.ofSeconds(5));
			assertThat(accepted).isEqualTo(4L);
			assertThat(one.acquire(route, "other", 1, 4).block()).isTrue();
			assertThat(two.acquire("other", "id", 1, 4).block()).isTrue();
			Duration ttl = redis.getExpire(RedisRouteQuota.key(route, "id")).block();
			assertThat(ttl).isPositive().isLessThanOrEqualTo(Duration.ofSeconds(8));
			assertThat(two.acquire(route, "id", 1, 4).delaySubscription(Duration.ofMillis(1050)).block()).isTrue();
		}
		finally {
			client.destroy();
		}
	}
}
