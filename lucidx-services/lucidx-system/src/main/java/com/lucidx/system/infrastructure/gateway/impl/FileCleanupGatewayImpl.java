package com.lucidx.system.infrastructure.gateway.impl;
import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.FileCleanupGateway;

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
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void stage(ObjectKey key, long actor) {
        schedule(key, actor, 300);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void confirm(ObjectKey key, long actor) {
        int count = sql.update("""
            delete from lx_file_cleanup
            where tenant_id = ? and object_key = ? and owner_user_id = ? and attempts = 0
            """, TenantContextHolder.tenantId(), key.value(), actor);
        if (count != 1) {
            throw new ServiceException(ErrorCode.CONFLICT, "文件上传凭证失效");
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void scheduleRemoval(ObjectKey key, long actor) {
        schedule(key, actor, 0);
    }

    @Override
    public int clean(int limit) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("清理数量必须在 1 到 100 之间");
        }
        int processed = 0;
        while (processed < limit && Boolean.TRUE.equals(transaction.execute(status -> removeOne()))) {
            processed++;
        }
        return processed;
    }

    private void schedule(ObjectKey key, long actor, int delaySeconds) {
        long tenant = TenantContextHolder.tenantId();
        if (tenant != key.tenantId()) {
            throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED);
        }
        String operator = Long.toString(actor);
        sql.update("""
            insert into lx_file_cleanup (tenant_id, object_key, owner_user_id, available_at, created_by, updated_by)
            values (?, ?, ?, clock_timestamp() + make_interval(secs => ?), ?, ?)
            """, tenant, key.value(), actor, delaySeconds, operator, operator);
    }

    private boolean removeOne() {
        // 后台只能取到已提交的清理任务。外部删除幂等，崩溃后可按原键重复执行。
        var tasks = sql.queryForList("""
            select object_key from lx_file_cleanup where available_at <= clock_timestamp()
            order by available_at, tenant_id, object_key limit 1 for update skip locked
            """, String.class);
        if (tasks.isEmpty()) {
            return false;
        }

        var key = new ObjectKey(tasks.getFirst());
        try {
            store.delete(key);
        } catch (IOException | RuntimeException error) {
            sql.update("""
                update lx_file_cleanup set attempts = attempts + 1, updated_at = now(),
                  available_at = clock_timestamp() + make_interval(secs => least(3600, 5 * (1 << least(attempts, 10))))
                where tenant_id = ? and object_key = ?
                """, key.tenantId(), key.value());
            log.warn("FILE_REMOVAL_RETRY tenantId={} errorType={}", key.tenantId(), error.getClass().getSimpleName());
            return true;
        }
        sql.update("delete from lx_file_cleanup where tenant_id = ? and object_key = ?", key.tenantId(), key.value());
        return true;
    }
}
