package com.lucidx.common.redis.property;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Redis starter 配置，前缀 {@code lucidx.redis}。
 *
 * <p>连接参数不在这里：走 Spring Boot 标准的 {@code spring.data.redis.*}（单机/哨兵/集群），
 * 这样 Nacos 里的 {@code shared-redis.yaml} 不需要为本框架改结构。</p>
 */
@ConfigurationProperties(prefix = "lucidx.redis")
public class LxRedisProperties {

    private final Lock lock = new Lock();
    /**
     * 总开关
     */
    private boolean enabled = true;
    /**
     * 所有 key 的一级前缀，便于与同实例的其他系统共库时区分
     */
    private String keyPrefix = "lucidx";
    /**
     * 是否在 key 中插入租户段；关掉会让不同租户的缓存互相污染，除非 key 本身已含租户
     */
    private boolean tenantKeyPrefix = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public void setKeyPrefix(String keyPrefix) {
        this.keyPrefix = keyPrefix;
    }

    public boolean isTenantKeyPrefix() {
        return tenantKeyPrefix;
    }

    public void setTenantKeyPrefix(boolean tenantKeyPrefix) {
        this.tenantKeyPrefix = tenantKeyPrefix;
    }

    public Lock getLock() {
        return lock;
    }

    /**
     * 分布式锁默认参数。
     */
    public static class Lock {

        /**
         * 获取锁的最长等待时间
         */
        private Duration waitTime = Duration.ofSeconds(3);

        /**
         * 持有锁的最长时间，防止进程崩溃后锁永久不释放
         */
        private Duration leaseTime = Duration.ofSeconds(30);

        public Duration getWaitTime() {
            return waitTime;
        }

        public void setWaitTime(Duration waitTime) {
            this.waitTime = waitTime;
        }

        public Duration getLeaseTime() {
            return leaseTime;
        }

        public void setLeaseTime(Duration leaseTime) {
            this.leaseTime = leaseTime;
        }
    }
}
