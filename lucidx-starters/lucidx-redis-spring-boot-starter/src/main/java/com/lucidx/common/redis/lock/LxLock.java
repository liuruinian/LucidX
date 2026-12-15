package com.lucidx.common.redis.lock;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.redis.property.LxRedisProperties;
import com.lucidx.common.redis.serializer.TenantAwareKeySerializer;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 分布式锁：把 Redisson 的 {@link RLock} 收敛成两种用法——「必须拿到锁」与「拿不到就算了」。
 *
 * <p>两个容易写错的地方在这里一次性处理掉：</p>
 * <ol>
 *   <li><b>释放要看持有者</b>：没拿到锁的线程也会走 finally，直接 {@code unlock()} 会抛
 *       {@code IllegalMonitorStateException} 并把真正的业务异常顶掉。这里先判断
 *       {@code isHeldByCurrentThread()}。</li>
 *   <li><b>必须给 leaseTime</b>：只用 watchdog 自动续期时，进程被杀也还能靠心跳续上，
 *       一旦网络分区就可能出现「锁永远不释放」。默认 30s 上限，宁可业务失败重试。</li>
 * </ol>
 *
 * <p>锁 key 天然带租户段（复用 {@link TenantAwareKeySerializer}），不同租户的同一业务号互不阻塞。</p>
 */
public class LxLock {

    private static final Logger log = LoggerFactory.getLogger(LxLock.class);

    private static final String LOCK_SEGMENT = "lock:";

    private final RedissonClient redissonClient;

    private final LxRedisProperties properties;

    private final TenantAwareKeySerializer keySerializer;

    public LxLock(RedissonClient redissonClient, LxRedisProperties properties) {
        this.redissonClient = redissonClient;
        this.properties = properties;
        this.keySerializer = new TenantAwareKeySerializer(properties);
    }

    /**
     * 使用默认等待/租约时间，拿不到锁抛 {@link ErrorCode#OPERATION_REJECTED}。
     */
    public <T> T execute(String businessKey, Supplier<T> action) {
        return execute(businessKey, properties.getLock().getWaitTime(), properties.getLock().getLeaseTime(), action);
    }

    public void execute(String businessKey, Runnable action) {
        execute(businessKey, () -> {
            action.run();
            return null;
        });
    }

    public <T> T execute(String businessKey, Duration waitTime, Duration leaseTime, Supplier<T> action) {
        RLock lock = lockFor(businessKey);
        if (!tryLock(lock, waitTime, leaseTime)) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                    "获取分布式锁超时，请稍后重试: " + lock.getName());
        }
        try {
            return action.get();
        } finally {
            unlock(lock);
        }
    }

    /**
     * 拿不到锁就返回 {@code false} 并跳过业务动作（适合定时任务防重）。
     */
    public boolean tryExecute(String businessKey, Runnable action) {
        return tryExecute(businessKey, properties.getLock().getWaitTime(), properties.getLock().getLeaseTime(), action);
    }

    public boolean tryExecute(String businessKey, Duration waitTime, Duration leaseTime, Runnable action) {
        RLock lock = lockFor(businessKey);
        if (!tryLock(lock, waitTime, leaseTime)) {
            return false;
        }
        try {
            action.run();
            return true;
        } finally {
            unlock(lock);
        }
    }

    /**
     * 业务 key 对应的真实 Redis key，便于排查（日志里直接输出它）。
     */
    public String lockKey(String businessKey) {
        return keySerializer.prefixed(LOCK_SEGMENT + businessKey);
    }

    private RLock lockFor(String businessKey) {
        return redissonClient.getLock(lockKey(businessKey));
    }

    private boolean tryLock(RLock lock, Duration waitTime, Duration leaseTime) {
        try {
            return lock.tryLock(waitTime.toMillis(), leaseTime.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "等待分布式锁时被中断: " + lock.getName(), e);
        }
    }

    private void unlock(RLock lock) {
        try {
            if (lock.isHeldByCurrentThread()) {
                lock.unlock();
            }
        } catch (RuntimeException e) {
            // 释放失败不应覆盖业务结果；锁会在 leaseTime 后自动过期
            log.warn("释放分布式锁失败（将由 leaseTime 兜底）: {}", lock.getName(), e);
        }
    }
}
