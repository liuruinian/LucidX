package com.lucidx.common.redis.serializer;

import com.lucidx.common.redis.property.LxRedisProperties;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.nio.charset.StandardCharsets;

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
    public byte[] serialize(String key) throws SerializationException {
        if (key == null) {
            return null;
        }
        return delegate.serialize(prefixed(key));
    }

    @Override
    public String deserialize(byte[] bytes) throws SerializationException {
        return delegate.deserialize(bytes);
    }

    /**
     * 计算实际写入 Redis 的 key，供测试与排查使用。
     */
    public String prefixed(String key) {
        String prefix = properties.getKeyPrefix() == null ? "" : properties.getKeyPrefix().trim();
        StringBuilder builder = new StringBuilder();
        if (!prefix.isEmpty()) {
            builder.append(prefix).append(':');
        }
        if (properties.isTenantKeyPrefix()) {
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
    public byte[] toBytes(String value) {
        return value == null ? null : delegate.serialize(value);
    }

    @Override
    public String toString() {
        return "TenantAwareKeySerializer(charset=" + StandardCharsets.UTF_8 + ")";
    }
}
