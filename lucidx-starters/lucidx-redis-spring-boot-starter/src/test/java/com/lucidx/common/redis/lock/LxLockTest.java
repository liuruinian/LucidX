package com.lucidx.common.redis.lock;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.redis.property.LxRedisProperties;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("分布式锁")
class LxLockTest {

    private RedissonClient redissonClient;
    private RLock rLock;
    private LxLock lock;

    @BeforeEach
    void setUp() {
        redissonClient = mock(RedissonClient.class);
        rLock = mock(RLock.class);
        when(redissonClient.getLock(anyString())).thenReturn(rLock);
        when(rLock.getName()).thenReturn("lucidx:platform:lock:k");
        lock = new LxLock(redissonClient, new LxRedisProperties());
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("拿到锁后执行并释放")
    void shouldExecuteAndRelease() throws Exception {
        when(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(rLock.isHeldByCurrentThread()).thenReturn(true);

        String result = lock.execute("k", () -> "ok");

        assertThat(result).isEqualTo("ok");
        verify(rLock).unlock();
    }

    @Test
    @DisplayName("拿不到锁抛 OPERATION_REJECTED，且不尝试释放别人的锁")
    void shouldFailWhenLockNotAcquired() throws Exception {
        when(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(false);

        assertThatThrownBy(() -> lock.execute("k", () -> "ok"))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
        verify(rLock, never()).unlock();
    }

    @Test
    @DisplayName("tryExecute 拿不到锁时返回 false 且不执行动作")
    void tryExecuteShouldSkipActionWhenNotAcquired() throws Exception {
        when(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(false);
        AtomicBoolean executed = new AtomicBoolean(false);

        boolean acquired = lock.tryExecute("k", () -> executed.set(true));

        assertThat(acquired).isFalse();
        assertThat(executed).isFalse();
    }

    @Test
    @DisplayName("非持有线程不释放锁（避免 IllegalMonitorStateException 顶掉业务异常）")
    void shouldNotUnlockWhenNotHeldByCurrentThread() throws Exception {
        when(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(rLock.isHeldByCurrentThread()).thenReturn(false);

        lock.execute("k", () -> "ok");

        verify(rLock, never()).unlock();
    }

    @Test
    @DisplayName("锁 key 带租户段，不同租户的同一业务号互不阻塞")
    void lockKeyShouldBeTenantScoped() {
        TenantContextHolder.set(LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L));
        String tenantAKey = lock.lockKey("order:1");

        TenantContextHolder.set(LxTenant.of(2L, "tenant-b", IsolationMode.ROW, 0L));
        String tenantBKey = lock.lockKey("order:1");

        assertThat(tenantAKey).isEqualTo("lucidx:tenant-a:lock:order:1");
        assertThat(tenantBKey).isEqualTo("lucidx:tenant-b:lock:order:1");
        assertThat(tenantAKey).isNotEqualTo(tenantBKey);
    }

    @Test
    @DisplayName("等待锁被中断时恢复中断标记并抛业务异常")
    void shouldRestoreInterruptFlag() throws Exception {
        when(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenThrow(new InterruptedException());

        assertThatThrownBy(() -> lock.execute("k", () -> "ok"))
                .isInstanceOf(ServiceException.class);
        assertThat(Thread.interrupted()).as("中断标记必须被恢复").isTrue();
    }

    @Test
    @DisplayName("默认等待/租约时间来自配置")
    void shouldUseConfiguredDurations() throws Exception {
        LxRedisProperties properties = new LxRedisProperties();
        properties.getLock().setWaitTime(Duration.ofMillis(120));
        properties.getLock().setLeaseTime(Duration.ofSeconds(7));
        LxLock configured = new LxLock(redissonClient, properties);
        when(rLock.tryLock(anyLong(), anyLong(), any(TimeUnit.class))).thenReturn(true);

        configured.execute("k", () -> "ok");

        verify(rLock).tryLock(120L, 7000L, TimeUnit.MILLISECONDS);
    }
}
