package com.lucidx.common.redis.property;

import java.time.Duration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Redis starter 配置，前缀 {@code lucidx.redis}。
 *
 * <p>连接参数不在这里：走 Spring Boot 标准的 {@code spring.data.redis.*}（单机/哨兵/集群），
 * 这样 Nacos 里的 {@code shared-redis.yaml} 不需要为本框架改结构。</p>
 */
@Validated
@ConfigurationProperties(prefix = "lucidx.redis")
public class LxRedisProperties {

	@Valid
	private final Lock lock = new Lock();
	/**
	 * 总开关
	 */
	private boolean enabled = true;
	/**
	 * 所有 key 的一级前缀，便于与同实例的其他系统共库时区分
	 */
	@NotBlank
	private String keyPrefix = "lucidx";
	/**
	 * 是否在 key 中插入租户段；关掉会让不同租户的缓存互相污染，除非 key 本身已含租户
	 */
	private boolean tenantKeyPrefix = true;

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public String getKeyPrefix() {
		return this.keyPrefix;
	}

	public void setKeyPrefix(String keyPrefix) {
		this.keyPrefix = keyPrefix;
	}

	public boolean isTenantKeyPrefix() {
		return this.tenantKeyPrefix;
	}

	public void setTenantKeyPrefix(boolean tenantKeyPrefix) {
		this.tenantKeyPrefix = tenantKeyPrefix;
	}

	public Lock getLock() {
		return this.lock;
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

		@AssertTrue(message = "锁等待时长不能为负，租期至少一毫秒")
		public boolean isTimingValid() {
			return this.waitTime != null && !this.waitTime.isNegative() && this.leaseTime != null
				&& this.leaseTime.compareTo(Duration.ofMillis(1)) >= 0;
		}

		public Duration getWaitTime() {
			return this.waitTime;
		}

		public void setWaitTime(Duration waitTime) {
			this.waitTime = waitTime;
		}

		public Duration getLeaseTime() {
			return this.leaseTime;
		}

		public void setLeaseTime(Duration leaseTime) {
			this.leaseTime = leaseTime;
		}
	}
}
