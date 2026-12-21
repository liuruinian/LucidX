package com.lucidx.common.core.util;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("雪花 ID 生成器")
class IdGeneratorTest {

	@Test
	@DisplayName("单线程连续生成严格递增")
	void shouldBeMonotonicInSingleThread() {
		long previous = IdGenerator.nextId();
		for (int index = 0; index < 10_000; index++) {
			long current = IdGenerator.nextId();
			assertThat(current).isGreaterThan(previous);
			previous = current;
		}
	}

	@Test
	@DisplayName("多线程并发生成不重复")
	void shouldNotDuplicateUnderConcurrency() throws InterruptedException {
		int threads = 8;
		int perThread = 5_000;
		Set<Long> ids = ConcurrentHashMap.newKeySet();
		CountDownLatch start = new CountDownLatch(1);
		CountDownLatch done = new CountDownLatch(threads);

		try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
			for (int index = 0; index < threads; index++) {
				pool.submit(() -> {
					try {
						start.await();
						for (int offset = 0; offset < perThread; offset++) {
							ids.add(IdGenerator.nextId());
						}
					}
					catch (InterruptedException failure) {
						Thread.currentThread().interrupt();
					}
					finally {
						done.countDown();
					}
				});
			}
			start.countDown();
			assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
		}

		assertThat(ids).hasSize(threads * perThread);
	}

	@Test
	@DisplayName("workerId 落在 10 位合法区间内")
	void workerIdShouldBeWithinRange() {
		assertThat(IdGenerator.workerId()).isBetween(0L, 1023L);
	}

	@Test
	@DisplayName("字符串形态可被解析为正整数")
	void nextIdStringShouldBeParsable() {
		String id = IdGenerator.nextIdString();

		assertThat(Long.parseLong(id)).isPositive();
		assertThat(id).doesNotStartWith("0");
	}
}
