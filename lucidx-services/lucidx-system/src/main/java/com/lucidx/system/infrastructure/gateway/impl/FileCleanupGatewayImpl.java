package com.lucidx.system.infrastructure.gateway.impl;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.FileCleanupGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@ConditionalOnProperty(name = "lucidx.storage.enabled", havingValue = "true")
public class FileCleanupGatewayImpl implements FileCleanupGateway {
	private static final Logger log = LoggerFactory.getLogger(FileCleanupGatewayImpl.class);

	private final JdbcTemplate sql;

	private final ObjectStore store;

	private final TransactionTemplate transaction;

	public FileCleanupGatewayImpl(JdbcTemplate sql, ObjectStore store, PlatformTransactionManager transactions) {
		this.sql = sql;
		this.store = store;
		this.transaction = new TransactionTemplate(transactions);
		this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void stage(ObjectKey key, long actor) {
		schedule(key, actor, "UPLOAD", 300, 300);
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public boolean heartbeat(ObjectKey key, long actor) {
		return this.sql.update("""
			update lx_file_cleanup set available_at = clock_timestamp() + make_interval(secs => 300),
				lease_until = clock_timestamp() + make_interval(secs => 300), updated_at = now()
			where tenant_id = ? and object_key = ? and owner_user_id = ? and kind = 'UPLOAD'
			and claim_token is null
			""", key.tenantId(), key.value(), actor) == 1;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void confirm(ObjectKey key, long actor) {
		int count = this.sql.update("""
			delete from lx_file_cleanup
			where tenant_id = ? and object_key = ? and owner_user_id = ? and kind = 'UPLOAD'
			and claim_token is null
			""", TenantContextHolder.tenantId(), key.value(), actor);
		if (count != 1) {
			throw new ServiceException(ErrorCode.CONFLICT, "文件上传凭证失效");
		}
	}

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void compensate(ObjectKey key, long actor) {
		long tenant = TenantContextHolder.tenantId();
		if (tenant != key.tenantId()) {
			throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED);
		}
		String operator = Long.toString(actor);
		this.sql.update("""
			insert into lx_file_cleanup
				(tenant_id, object_key, owner_user_id, available_at, kind, created_by, updated_by)
			values (?, ?, ?, clock_timestamp(), 'DELETE', ?, ?)
			on conflict (tenant_id, object_key) do update set kind = 'DELETE', available_at = clock_timestamp(),
				attempts = 0, lease_until = null, claim_token = null, updated_at = now(),
				updated_by = excluded.updated_by
			""", tenant, key.value(), actor, operator, operator);
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void scheduleRemoval(ObjectKey key, long actor) {
		schedule(key, actor, "DELETE", 0, 0);
	}

	@Override
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public int clean(int limit) {
		if (limit < 1 || limit > 100) {
			throw new IllegalArgumentException("清理数量必须在 1 到 100 之间");
		}
		int processed = 0;
		while (processed < limit) {
			Claim claim = this.transaction.execute(status -> claimOne());
			if (claim == null) {
				break;
			}
			try {
				this.store.delete(claim.key());
			}
			catch (IOException | RuntimeException error) {
				this.transaction.executeWithoutResult(status -> retry(claim));
				log.warn("FILE_REMOVAL_RETRY tenantId={} errorType={}", claim.key().tenantId(),
						error.getClass().getSimpleName());
				processed++;
				continue;
			}
			this.transaction.executeWithoutResult(status -> finish(claim));
			processed++;
		}
		return processed;
	}

	private void schedule(ObjectKey key, long actor, String kind, int delaySeconds, int leaseSeconds) {
		long tenant = TenantContextHolder.tenantId();
		if (tenant != key.tenantId()) {
			throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED);
		}
		String operator = Long.toString(actor);
		this.sql.update("""
			insert into lx_file_cleanup
				(tenant_id, object_key, owner_user_id, available_at, kind, lease_until, created_by, updated_by)
			values (?, ?, ?, clock_timestamp() + make_interval(secs => ?), ?,
				clock_timestamp() + make_interval(secs => ?), ?, ?)
			""", tenant, key.value(), actor, delaySeconds, kind, leaseSeconds, operator, operator);
	}

	private Claim claimOne() {
		List<String> tasks = this.sql.queryForList("""
			select object_key from lx_file_cleanup where available_at <= clock_timestamp()
			and (lease_until is null or lease_until <= clock_timestamp())
			order by available_at, tenant_id, object_key limit 1 for update skip locked
			""", String.class);
		if (tasks.isEmpty()) {
			return null;
		}

		ObjectKey key = new ObjectKey(tasks.getFirst());
		UUID token = UUID.randomUUID();
		this.sql.update("""
			update lx_file_cleanup set lease_until = clock_timestamp() + make_interval(secs => 60),
				claim_token = ?, updated_at = now()
			where tenant_id = ? and object_key = ?
			""", token, key.tenantId(), key.value());
		return new Claim(key, token);
	}

	private void finish(Claim claim) {
		this.sql.update("delete from lx_file_cleanup where tenant_id = ? and object_key = ? and claim_token = ?",
				claim.key().tenantId(), claim.key().value(), claim.token());
	}

	private void retry(Claim claim) {
		this.sql.update("""
			update lx_file_cleanup set attempts = attempts + 1, updated_at = now(), lease_until = null,
				claim_token = null,
				available_at = clock_timestamp() + make_interval(secs => least(3600, 5 * (1 <<\
				least(attempts, 10))))
			where tenant_id = ? and object_key = ? and claim_token = ?
			""", claim.key().tenantId(), claim.key().value(), claim.token());
	}

	private record Claim(ObjectKey key, UUID token) {
	}
}
