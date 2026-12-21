package com.lucidx.system.app.service.support;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.system.domain.event.PolicyChanged;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

/** 仅缓存不可变结果。业务写事务不发布未提交的权限，请求内再次读取也要核对数据库修订号。 */
@Component
public class PolicySnapshotCache implements MeterBinder {
	private static final Logger log = LoggerFactory.getLogger(PolicySnapshotCache.class);

	private static final String REQUEST_KEY = PolicySnapshotCache.class.getName();

	private static final int REQUEST_CAPACITY = 32;

	private final Cache<Key<?>, Snapshot> shared;

	public PolicySnapshotCache() {
		this(Caffeine.newBuilder()
			.maximumWeight(256_000)
			.weigher((Key<?> key, Snapshot snapshot) -> snapshot.weight())
			.expireAfterWrite(Duration.ofSeconds(30))
			.recordStats()
			.build());
	}

	PolicySnapshotCache(Cache<Key<?>, Snapshot> shared) {
		this.shared = shared;
	}

	@Override
	public void bindTo(MeterRegistry registry) {
		registry.gauge("lucidx.policy.snapshots", this.shared, Cache::estimatedSize);
		registry.gauge("lucidx.policy.hit.ratio", this.shared, cache -> cache.stats().hitRate());
	}

	public <T> T resolve(Key<T> key, String revision, Supplier<T> source) {
		if (revision == null || revision.isBlank()) {
			throw new IllegalStateException("缺少权限修订号");
		}
		if (TransactionSynchronizationManager.isActualTransactionActive()
			&& !TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
			return key.checked(source.get());
		}

		Snapshot cached = lookup(key, revision);
		if (cached != null) {
			return key.checked(cached.value());
		}

		// 只捕获缓存读写故障。数据库异常、类型错误和主体不一致必须向上抛出。
		T computed = key.checked(source.get());
		Snapshot snapshot = new Snapshot(revision, computed);
		try {
			this.shared.put(key, snapshot);
		}
		catch (RuntimeException failure) {
			warn("write", failure);
		}
		rememberSafely(key, snapshot);
		return computed;
	}

	private @Nullable Snapshot lookup(Key<?> key, String revision) {
		try {
			Snapshot local = requestEntries().map(entries -> entries.values.get(key)).orElse(null);
			if (local != null && local.revision().equals(revision)) {
				return local;
			}

			Snapshot cached = this.shared.getIfPresent(key);
			if (cached == null || !cached.revision().equals(revision)) {
				return null;
			}
			remember(key, cached);
			return cached;
		}
		catch (RuntimeException failure) {
			warn("read", failure);
			return null;
		}
	}

	private void rememberSafely(Key<?> key, Snapshot snapshot) {
		try {
			remember(key, snapshot);
		}
		catch (RuntimeException failure) {
			warn("request", failure);
		}
	}

	private void remember(Key<?> key, Snapshot snapshot) {
		requestEntries().ifPresent(entries -> {
			if (entries.values.size() < REQUEST_CAPACITY) {
				entries.values.put(key, snapshot);
			}
		});
	}

	private Optional<RequestEntries> requestEntries() {
		RequestAttributes request = RequestContextHolder.getRequestAttributes();
		if (request == null) {
			return Optional.empty();
		}
		Object value = request.getAttribute(REQUEST_KEY, RequestAttributes.SCOPE_REQUEST);
		if (value instanceof RequestEntries entries) {
			return Optional.of(entries);
		}
		RequestEntries entries = new RequestEntries();
		request.setAttribute(REQUEST_KEY, entries, RequestAttributes.SCOPE_REQUEST);
		return Optional.of(entries);
	}

	private static final class RequestEntries {

		private final Map<Key<?>, Snapshot> values = new HashMap<>();
	}

	@TransactionalEventListener(fallbackExecution = true)
	public void invalidate(PolicyChanged change) {
		try {
			this.shared.asMap().keySet().removeIf(key -> key.tenantId() == change.tenantId());
		}
		catch (RuntimeException failure) {
			warn("invalidate", failure);
		}
	}

	private static void warn(String operation, RuntimeException failure) {
		log.warn("POLICY_CACHE_FAILURE operation={} type={}", operation, failure.getClass().getSimpleName());
	}

	public record Key<T>(long tenantId, long userId, long version, String operation, Class<T> type) {
		T checked(Object value) {
			boolean matches = switch (value) {
				case DataScopePolicy scope -> matches(scope.tenantId(), scope.userId(), scope.sessionVersion())
					&& this.operation.equals(scope.permission());
				case FieldPolicySnapshot fields -> matches(fields.tenantId(), fields.userId(), fields.sessionVersion())
					&& this.operation.equals(fields.operation());
				case PermissionSnapshotDTO grants ->
					matches(grants.tenantId(), grants.userId(), grants.sessionVersion());
				default -> false;
			};
			if (!matches || !this.type.isInstance(value)) {
				throw new IllegalStateException("权限快照的主体、版本或操作不匹配");
			}
			return this.type.cast(value);
		}

		private boolean matches(Long tenant, Long user, Long sessionVersion) {
			return Objects.equals(this.tenantId, tenant) && Objects.equals(this.userId, user)
				&& Objects.equals(this.version, sessionVersion);
		}
	}

	record Snapshot(String revision, Object value) {
		int weight() {
			return 32 + switch (this.value) {
				case DataScopePolicy scope -> scope.departmentIds().size() + scope.organizationIds().size();
				case FieldPolicySnapshot fields -> fields.fields().size();
				case PermissionSnapshotDTO grants -> grants.roles().size() + grants.permissions().size();
				default -> throw new IllegalStateException("不支持的缓存类型");
			};
		}
	}
}
