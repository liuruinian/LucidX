package com.lucidx.common.redis.serializer;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import com.lucidx.common.redis.property.LxRedisProperties;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import org.jspecify.annotations.Nullable;

import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * 带租户段的 key 序列化器：{@code lucidx:{tenantCode}:{businessKey}}。
 *
 * <p>为什么放在序列化层而不是让业务拼：业务代码只要写 {@code order:1}，
 * 就自动落到 {@code lucidx:tenant-a:order:1}；漏拼一个 key 就会造成跨租户串数据，
 * 而这种 bug 在小流量下几乎不会暴露。</p>
 *
 * <p>没有租户上下文时使用 {@code platform} 段（例如启动预热、全局黑名单），
 * 与租户数据物理隔离，不会误判为某个租户的数据。</p>
 *
 * <p>注意：{@link #deserialize} 返回原始字节的字符串，<b>不会</b>剥掉前缀——Redis 返回的
 * key 本来就是完整形态，剥掉反而让 {@code keys()}/{@code scan()} 的结果与实际不符。</p>
 */
public class TenantAwareKeySerializer implements RedisSerializer<String> {

	/**
	 * 无租户上下文时使用的 key 段
	 */
	public static final String PLATFORM_SEGMENT = "platform";

	private final StringRedisSerializer delegate = StringRedisSerializer.UTF_8;

	private final LxRedisProperties properties;

	public TenantAwareKeySerializer(LxRedisProperties properties) {
		this.properties = properties;
	}

	@Override
	public byte @Nullable [] serialize(@Nullable String key) throws SerializationException {
		return Optional.ofNullable(key).map(this::prefixed).map(this.delegate::serialize).orElse(null);
	}

	@Override
	public @Nullable String deserialize(byte @Nullable [] bytes) throws SerializationException {
		return this.delegate.deserialize(bytes);
	}

	/**
	 * 计算实际写入 Redis 的 key，供测试与排查使用。
	 */
	public String prefixed(String key) {
		String prefix = this.properties.getKeyPrefix() == null ? "" : this.properties.getKeyPrefix().trim();
		StringBuilder builder = new StringBuilder();
		if (!prefix.isEmpty()) {
			builder.append(prefix).append(':');
		}
		if (this.properties.isTenantKeyPrefix()) {
			builder.append(currentTenantSegment()).append(':');
		}
		return builder.append(key).toString();
	}

	private String currentTenantSegment() {
		LxTenant tenant = TenantContextHolder.getOrNull();
		if (tenant == null || tenant.tenantCode() == null || tenant.tenantCode().isBlank()) {
			return PLATFORM_SEGMENT;
		}
		return tenant.tenantCode();
	}

	/**
	 * 便于与 Byte 数组转换保持一致的编码入口。
	 */
	public byte @Nullable [] toBytes(@Nullable String value) {
		return Optional.ofNullable(value).map(this.delegate::serialize).orElse(null);
	}

	@Override
	public String toString() {
		return "TenantAwareKeySerializer(charset=" + StandardCharsets.UTF_8 + ")";
	}
}
