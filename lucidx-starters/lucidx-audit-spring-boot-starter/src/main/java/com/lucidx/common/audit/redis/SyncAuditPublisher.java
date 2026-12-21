package com.lucidx.common.audit.redis;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.audit.property.AuditProperties;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

/**
 * Auth 的原生 Servlet 发送源；只等待已有 Redis 栈入队，不同步调用审计中心。
 */
public class SyncAuditPublisher {
    private final StringRedisTemplate redis;
    private final AuditProperties properties;

    public SyncAuditPublisher(StringRedisTemplate redis, AuditProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    public void append(AuditEvent event) {
        AuditRedisScripts.validate(properties, event);
        String result;
        try {
            String stream = AuditRedisScripts.key(properties.getSource());
            result = redis.execute(
                AuditRedisScripts.APPEND,
                List.of(stream, stream + ":dead"),
                AuditJson.encode(event),
                String.valueOf(properties.getMaxPending())
            );
        } catch (org.springframework.dao.DataAccessException error) {
            throw AuditRedisScripts.unavailable();
        }
        if (result == null) throw AuditRedisScripts.unavailable();
    }
}
