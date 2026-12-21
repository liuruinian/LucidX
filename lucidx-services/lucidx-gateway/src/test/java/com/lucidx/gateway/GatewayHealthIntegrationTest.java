package com.lucidx.gateway;

import java.time.Duration;

import com.lucidx.common.logging.metrics.MetricsEndpoint;
import com.lucidx.test.support.health.ServiceHealthContract;
import io.lettuce.core.ClientOptions;
import org.junit.jupiter.api.Test;
import reactor.netty.http.client.HttpClient;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.config.HttpClientProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettucePoolingClientConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = LxGatewayApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
	properties = {"spring.cloud.nacos.config.enabled=false", "spring.cloud.nacos.discovery.enabled=false"})
class GatewayHealthIntegrationTest extends ServiceHealthContract {

	@Autowired
	GatewayHealthIntegrationTest(Environment environment) {
		super(environment);
	}

	@DynamicPropertySource
	static void configure(DynamicPropertyRegistry registry) {
		redis(registry);
		registry.add("spring.data.redis.timeout", () -> "2450ms");
		registry.add("spring.data.redis.connect-timeout", () -> "1800ms");
		registry.add("lucidx.redis.client.io-threads", () -> 3);
		registry.add("lucidx.redis.client.queue-capacity", () -> 600);
	}

	@Test
	void prometheusIsAuthenticatedAndSeparateFromBusinessTraffic(@Autowired MetricsEndpoint endpoint) throws Exception {
		assertPrivateMetrics(endpoint.port(), "lucidx_http_permits", "lucidx_gateway_admission");
	}

	@Test
	void nettyProxyUsesAFixedPoolAndWillNotReplayWrites(@Autowired ApplicationContext context) {
		HttpClientProperties settings = context
				.getBean(org.springframework.cloud.gateway.config.HttpClientProperties.class);
		HttpClient client = context.getBean(reactor.netty.http.client.HttpClient.class);

		assertThat(settings.getConnectTimeout()).isEqualTo(3000);
		assertThat(settings.getResponseTimeout()).isEqualTo(Duration.ofSeconds(30));
		assertThat(settings.getPool().getType().name()).isEqualTo("FIXED");
		assertThat(settings.getPool().getMaxConnections()).isEqualTo(64);
		assertThat(settings.getPool().getAcquireTimeout()).isEqualTo(500L);
		assertThat(client.configuration().isRetryDisabled()).isTrue();
	}

	@Test
	void usesSharedLettuceLimitsWithoutStartingRedisson(
		@Autowired LettuceConnectionFactory factory,
		@Autowired ApplicationContext context
	) {
		LettuceClientConfiguration client = factory.getClientConfiguration();
		ClientOptions options = client.getClientOptions().orElseThrow();

		assertThat(client.getCommandTimeout()).isEqualTo(Duration.ofMillis(2450));
		assertThat(options.getSocketOptions().getConnectTimeout()).isEqualTo(Duration.ofMillis(1800));
		assertThat(client).isInstanceOf(LettucePoolingClientConfiguration.class);
		assertThat(client.getClientResources().orElseThrow().ioThreadPoolSize()).isEqualTo(3);
		assertThat(options.getRequestQueueSize()).isEqualTo(600);
		assertThat(options.getDisconnectedBehavior()).isEqualTo(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
		assertThat(factory.getClusterConfiguration().getMaxRedirects()).isEqualTo(3);
		assertThat(context.containsBean("lxRedissonClient")).isFalse();
	}
}
