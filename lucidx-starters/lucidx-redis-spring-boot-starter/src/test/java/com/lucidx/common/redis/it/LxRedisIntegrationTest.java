package com.lucidx.common.redis.it;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import com.lucidx.common.redis.autoconfigure.LxRedisAutoConfiguration;
import com.lucidx.common.redis.lock.LxLock;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.test.support.container.LxRedisContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Redis 端到端验证：真实 Redis + 真实 Lettuce/Redisson + 真实租户 key 前缀。
 *
 * <p>锁互斥必须用真容器验，mock 只能证明「调了 unlock」，证明不了两个进程真的互斥。</p>
 */
@SpringBootTest(classes = LxRedisTestApplication.class)
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("Redis 端到端（真实容器）")
class LxRedisIntegrationTest {

	private static final LxTenant TENANT_A = LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L);
	private static final LxTenant TENANT_B = LxTenant.of(2L, "tenant-b", IsolationMode.ROW, 0L);

	private final RedisTemplate<String, Object> template;

	private final StringRedisTemplate raw;

	private final LxLock lock;

	private final RedissonClient redissonClient;

	@Autowired
	LxRedisIntegrationTest(
		@Qualifier(LxRedisAutoConfiguration.TEMPLATE_BEAN_NAME) RedisTemplate<String, Object> template,
		StringRedisTemplate raw,
		LxLock lock,
		RedissonClient redissonClient
	) {
		this.template = template;
		this.raw = raw;
		this.lock = lock;
		this.redissonClient = redissonClient;
	}

	@DynamicPropertySource
	static void redisProperties(DynamicPropertyRegistry registry) {
		GenericContainer<?> redis = LxRedisContainer.get();
		registry.add("spring.data.redis.host", redis::getHost);
		registry.add("spring.data.redis.lettuce.pool.max-active", () -> 11);
		registry.add("spring.data.redis.lettuce.pool.min-idle", () -> 1);
		registry.add("lucidx.redis.client.io-threads", () -> 3);
		registry.add("lucidx.redis.client.computation-threads", () -> 5);
		registry.add("spring.data.redis.port", () -> redis.getMappedPort(LxRedisContainer.REDIS_PORT));
	}

	@Test
	void redissonHonorsTheSameConnectionLimitsAndDoesNotReplayWrites() {
		Config config = this.redissonClient.getConfig();
		SingleServerConfig single = config.useSingleServer();

		assertThat(config.getThreads()).isEqualTo(5);
		assertThat(config.getNettyThreads()).isEqualTo(3);
		assertThat(single.getConnectionPoolSize()).isEqualTo(11);
		assertThat(single.getConnectionMinimumIdleSize()).isEqualTo(1);
		assertThat(single.getRetryAttempts()).isZero();
		assertThat(single.getTimeout()).isEqualTo(3000);
		assertThat(single.getConnectTimeout()).isEqualTo(3000);
	}

	@Test
	void typedCacheRejectsForeignClassNames() {
		TenantContextHolder.set(TENANT_A);
		this.template.opsForValue().set("foreign", new java.io.File("value-only"));

		assertThatThrownBy(() -> this.template.opsForValue().get("foreign"))
			.hasRootCauseInstanceOf(com.fasterxml.jackson.databind.exc.InvalidTypeIdException.class);
	}

	@BeforeEach
	void cleanUp() {
		TenantContextHolder.clear();
		this.redissonClient.getKeys().flushall();
	}

	@AfterEach
	void clearContext() {
		TenantContextHolder.clear();
	}

	@Test
	@DisplayName("缓存对象带类型与时间取回不丢信息，key 落在租户段下")
	void templateShouldRoundTripTypedValueUnderTenantKey() {
		TenantContextHolder.set(TENANT_A);
		CachedOrder order = new CachedOrder(7L, "中文内容", OffsetDateTime.parse("2026-12-14T08:30:00+08:00"));

		this.template.opsForValue().set("order:7", order);
		Object cached = this.template.opsForValue().get("order:7");

		assertThat(cached).isEqualTo(order);
		assertThat(this.redissonClient.getKeys().countExists("lucidx:tenant-a:order:7")).isEqualTo(1);
	}

	@Test
	@DisplayName("旧 Jackson 2 类型 JSON 样本仍可按租户 key 直接读取")
	void readsLegacyTypedCachePayload() {
		TenantContextHolder.set(TENANT_A);
		String legacy = "{\"@class\":\"com.lucidx.common.redis.it.LxRedisIntegrationTest$CachedOrder\","
			+ "\"id\":[\"java.lang.Long\",7],\"name\":\"legacy\","
			+ "\"createdAt\":[\"java.time.OffsetDateTime\",\"2026-12-14T08:30:00+08:00\"]}";
		this.raw.opsForValue().set("lucidx:tenant-a:legacy:order", legacy);

		assertThat(this.template.opsForValue().get("legacy:order"))
			.isEqualTo(new CachedOrder(7L, "legacy", OffsetDateTime.parse("2026-12-14T08:30:00+08:00")));
	}

	@Test
	@DisplayName("同一业务 key 在不同租户下互不可见")
	void sameBusinessKeyShouldBeIsolatedBetweenTenants() {
		TenantContextHolder.set(TENANT_A);
		this.template.opsForValue().set("cache:flag", "tenant-a-value");

		TenantContextHolder.set(TENANT_B);
		assertThat(this.template.opsForValue().get("cache:flag")).isNull();

		TenantContextHolder.clear();
		assertThat(this.template.opsForValue().get("cache:flag"))
			.as("无租户上下文时落到 platform 段，不应读到租户数据")
			.isNull();
	}

	@Test
	@DisplayName("同一租户同一业务 key 的锁互斥：第二个请求拿不到锁")
	void lockShouldBeMutuallyExclusive() throws Exception {
		TenantContextHolder.set(TENANT_A);
		CountDownLatch acquired = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		AtomicReference<Throwable> holderFailure = new AtomicReference<>();

		Thread holder = new Thread(() -> {
			try {
				// 锁 key 依赖租户上下文：子线程必须显式传递，否则会落到 platform 段
				TenantContextHolder.runWith(TENANT_A, () -> this.lock.execute(
					"order:1", Duration.ofSeconds(3), Duration.ofSeconds(10), () -> {
						acquired.countDown();
						awaitQuietly(release);
						return null;
					}));
			}
			catch (Throwable exception) {
				holderFailure.set(exception);
			}
		}, "lx-lock-holder");
		holder.start();

		assertThat(acquired.await(10, TimeUnit.SECONDS)).isTrue();
		boolean secondAcquired = this.lock.tryExecute("order:1", Duration.ofMillis(300), Duration.ofSeconds(5), () -> {
		});
		assertThat(secondAcquired).as("持锁期间第二个请求必须拿不到锁").isFalse();

		release.countDown();
		holder.join(TimeUnit.SECONDS.toMillis(10));
		assertThat(holderFailure.get()).isNull();

		assertThat(this.lock.tryExecute("order:1", Duration.ofSeconds(3), Duration.ofSeconds(5), () -> {
		})).as("释放后应能重新拿到锁").isTrue();
	}

	@Test
	@DisplayName("不同租户的同一业务 key 互不阻塞")
	void locksOfDifferentTenantsShouldNotBlockEachOther() throws Exception {
		CountDownLatch tenantAHolds = new CountDownLatch(1);
		CountDownLatch releaseTenantA = new CountDownLatch(1);
		AtomicReference<Throwable> failure = new AtomicReference<>();

		Thread tenantAThread = new Thread(() -> {
			TenantContextHolder.runWith(TENANT_A, () -> this.lock.execute("order:9", Duration.ofSeconds(3),
					Duration.ofSeconds(10), () -> {
				tenantAHolds.countDown();
				awaitQuietly(releaseTenantA);
				return null;
			}));
		}, "lx-tenant-a-lock");
		tenantAThread.setUncaughtExceptionHandler((thread, error) -> failure.set(error));
		tenantAThread.start();

		assertThat(tenantAHolds.await(10, TimeUnit.SECONDS)).isTrue();

		boolean tenantBAcquired = TenantContextHolder.callWith(TENANT_B,
			() -> this.lock.tryExecute("order:9", Duration.ofMillis(500), Duration.ofSeconds(5), () -> {
			}));
		releaseTenantA.countDown();
		tenantAThread.join(TimeUnit.SECONDS.toMillis(10));

		assertThat(tenantBAcquired).as("租户 B 不应被租户 A 的锁挡住").isTrue();
		assertThat(failure.get()).isNull();
	}

	@Test
	@DisplayName("业务异常不会被锁释放逻辑吞掉")
	void businessExceptionShouldPropagate() {
		TenantContextHolder.set(TENANT_A);

		assertThatThrownBy(() -> this.lock.execute("order:2", () -> {
			throw new IllegalStateException("boom");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(this.lock.tryExecute("order:2", () -> {
		})).as("异常后锁必须已释放").isTrue();
	}

	private void awaitQuietly(CountDownLatch latch) {
		try {
			latch.await(15, TimeUnit.SECONDS);
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * 缓存值：record 是 final 类型，用来验证 default typing 在 final 类型上也生效。
	 */
	record CachedOrder(Long id, String name, OffsetDateTime createdAt) {
	}
}
