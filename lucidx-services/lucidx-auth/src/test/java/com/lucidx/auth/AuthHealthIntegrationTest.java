package com.lucidx.auth;

import java.time.Duration;

import com.lucidx.common.logging.metrics.MetricsEndpoint;
import com.lucidx.test.support.health.ServiceHealthContract;
import feign.Client;
import feign.Request;
import feign.Retryer;
import feign.hc5.ApacheHttp5Client;
import io.lettuce.core.ClientOptions;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JCircuitBreakerFactory;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4JConfigurationProperties;
import org.springframework.cloud.client.circuitbreaker.CircuitBreaker;
import org.springframework.cloud.openfeign.loadbalancer.FeignBlockingLoadBalancerClient;
import org.springframework.cloud.openfeign.support.FeignHttpClientProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettucePoolingClientConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = LxAuthApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
	properties = {"spring.cloud.nacos.config.enabled=false", "spring.cloud.nacos.discovery.enabled=false"})
class AuthHealthIntegrationTest extends ServiceHealthContract {

	@Autowired
	AuthHealthIntegrationTest(Environment environment) {
		super(environment);
	}

	@DynamicPropertySource
	static void configure(DynamicPropertyRegistry registry) {
		redis(registry);
		registry.add("lucidx.http.max-connections", () -> 23);
		registry.add("lucidx.http.max-concurrent", () -> 4);
		registry.add("lucidx.http.connect-timeout-ms", () -> 1450);
		registry.add("lucidx.http.response-timeout-ms", () -> 4200);
		registry.add("lucidx.http.minimum-calls", () -> 3);
		registry.add("spring.data.redis.timeout", () -> "2450ms");
		registry.add("spring.data.redis.connect-timeout", () -> "1800ms");
		registry.add("lucidx.redis.client.io-threads", () -> 3);
		registry.add("lucidx.redis.client.queue-capacity", () -> 600);
		for (String key : java.util.List.of("AUTH_WEB_CLIENT_SECRET", "BFF_AUTH_CLIENT_SECRET",
				"AUTH_SERVICE_CLIENT_SECRET")) {
			String secret = java.util.UUID.randomUUID().toString();
			registry.add(key, () -> secret);
		}
	}

	@Test
	void prometheusIsAuthenticatedAndSeparateFromBusinessTraffic(@Autowired MetricsEndpoint endpoint) throws Exception {
		assertPrivateMetrics(endpoint.port(), "lucidx_audit_pending", "lucidx_http_permits");
	}

	@Test
	void feignUsesBoundedApachePoolAndExplicitNonRetryingOptions(@Autowired ApplicationContext context) {
		FeignBlockingLoadBalancerClient lb = (FeignBlockingLoadBalancerClient) context.getBean(Client.class);
		FeignHttpClientProperties pool = context.getBean(FeignHttpClientProperties.class);
		Request.Options options = context.getBean(Request.Options.class);

		assertThat(lb.getDelegate()).isInstanceOf(ApacheHttp5Client.class);
		assertThat(pool.getMaxConnections()).isEqualTo(23);
		assertThat(pool.getMaxConnectionsPerRoute()).isEqualTo(23);
		assertThat(options.connectTimeoutMillis()).isEqualTo(1450);
		assertThat(options.readTimeoutMillis()).isEqualTo(4200);
		assertThat(options.isFollowRedirects()).isFalse();
		assertThat(context.getBean(Retryer.class)).isSameAs(Retryer.NEVER_RETRY);
		assertThat(context.containsBean("lxAuditWebClient")).isTrue();
	}

	@Test
	void feignCircuitBreakerAndSemaphoreAreActive(@Autowired ApplicationContext context) {
		Resilience4JCircuitBreakerFactory factory = context.getBean(Resilience4JCircuitBreakerFactory.class);
		Resilience4JConfigurationProperties settings = context.getBean(Resilience4JConfigurationProperties.class);

		assertThat(settings.isEnableSemaphoreDefaultBulkhead()).isTrue();
		assertThat(factory.getBulkheadProvider()).isNotNull();
		CircuitBreaker breaker = factory.create("testDependency");
		String result = breaker.run(() -> "ok");
		io.github.resilience4j.circuitbreaker.CircuitBreaker state = factory.getCircuitBreakerRegistry()
				.find("testDependency").orElseThrow();

		assertThat(result).isEqualTo("ok");
		assertThat(state.getCircuitBreakerConfig().getMinimumNumberOfCalls()).isEqualTo(3);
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
		assertThat(context.containsBean("lxAuditRelay")).isTrue();
		assertThat(context.containsBean("auditDeliveryTask")).isTrue();
	}
}
