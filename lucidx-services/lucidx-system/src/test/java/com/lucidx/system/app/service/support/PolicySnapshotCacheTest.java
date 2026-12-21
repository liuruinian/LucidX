package com.lucidx.system.app.service.support;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import com.github.benmanes.caffeine.cache.Cache;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.system.domain.event.PolicyChanged;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PolicySnapshotCacheTest {
	private static final String ACTION = "system:user:list";

	private static final PolicySnapshotCache.Key<DataScopePolicy> KEY =
		new PolicySnapshotCache.Key<>(7, 23, 12, ACTION, DataScopePolicy.class);

	private final AtomicInteger loads = new AtomicInteger();

	private final Supplier<DataScopePolicy> source = () -> {
		this.loads.incrementAndGet();
		return DataScopePolicy.deny(7L, 23L, 12L, ACTION);
	};

	@AfterEach
	void finishRequest() {
		RequestContextHolder.resetRequestAttributes();
	}

	@Test
	void snapshotRequiresBothSessionAndDatabaseRevisionAndSupportsActiveEviction() {
		PolicySnapshotCache cache = new PolicySnapshotCache();

		cache.resolve(KEY, "one", this.source);
		cache.resolve(KEY, "one", this.source);
		cache.resolve(KEY, "two", this.source);
		cache.invalidate(new PolicyChanged(8));
		cache.resolve(KEY, "two", this.source);
		cache.invalidate(new PolicyChanged(7));
		cache.resolve(KEY, "two", this.source);

		assertThat(this.loads).hasValue(3);
	}

	@Test
	void invalidSourceAndPoisonedCacheNeverAuthorizeAnotherSubject() {
		PolicySnapshotCache cache = new PolicySnapshotCache();
		assertThatThrownBy(() -> cache.resolve(KEY, "one", () -> DataScopePolicy.deny(8L, 23L, 12L, ACTION)))
			.isInstanceOf(IllegalStateException.class);

		assertThat(cache.resolve(KEY, "one", this.source).tenantId()).isEqualTo(7L);
		assertThat(this.loads).hasValue(1);
	}

	@Test
	void identityAndOperationAreAlwaysPartOfTheKey() {
		PolicySnapshotCache cache = new PolicySnapshotCache();

		cache.resolve(KEY, "one", this.source);
		cache.resolve(new PolicySnapshotCache.Key<>(8, 23, 12, ACTION, DataScopePolicy.class), "one",
			() -> DataScopePolicy.deny(8L, 23L, 12L, ACTION));
		cache.resolve(new PolicySnapshotCache.Key<>(7, 24, 12, ACTION, DataScopePolicy.class), "one",
			() -> DataScopePolicy.deny(7L, 24L, 12L, ACTION));
		DataScopePolicy changed = cache.resolve(new PolicySnapshotCache.Key<>(7, 23, 13, ACTION, DataScopePolicy.class),
				"one",
			() -> DataScopePolicy.deny(7L, 23L, 13L, ACTION));
		DataScopePolicy other = cache.resolve(
			new PolicySnapshotCache.Key<>(7, 23, 12, "system:user:export", DataScopePolicy.class), "one",
			() -> DataScopePolicy.deny(7L, 23L, 12L, "system:user:export"));

		assertThat(changed.sessionVersion()).isEqualTo(13);
		assertThat(other.permission()).isEqualTo("system:user:export");
	}

	@Test
	@SuppressWarnings("unchecked")
	void requestMemoizationSurvivesAStoreFailureButNeverMasksASourceFailure() {
		Cache<PolicySnapshotCache.Key<?>, PolicySnapshotCache.Snapshot> storage = mock(Cache.class);
		when(storage.getIfPresent(any())).thenThrow(new IllegalStateException("read failed"));
		doThrow(new IllegalStateException("write failed")).when(storage).put(any(), any());
		PolicySnapshotCache cache = new PolicySnapshotCache(storage);
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));

		DataScopePolicy first = cache.resolve(KEY, "one", this.source);
		DataScopePolicy second = cache.resolve(KEY, "one", this.source);

		assertThat(first).isSameAs(second);
		verify(storage).getIfPresent(KEY);
		RequestContextHolder.resetRequestAttributes();
		assertThatThrownBy(() -> cache.resolve(KEY, "one", () -> {
			throw new IllegalStateException("database failed");
		})).hasMessage("database failed");
		assertThat(this.loads).hasValue(1);
	}
}
