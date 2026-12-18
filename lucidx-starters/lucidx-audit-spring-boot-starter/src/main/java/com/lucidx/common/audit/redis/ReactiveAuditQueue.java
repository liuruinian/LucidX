package com.lucidx.common.audit.redis;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.audit.property.AuditProperties;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.List;

/**
 * BFF 全程响应式入队，待确认条目留存至收到中心 ACK，应用重启可重新读取。
 */
public class ReactiveAuditQueue {
    private final ReactiveStringRedisTemplate redis;
    private final AuditProperties properties;

    public ReactiveAuditQueue(ReactiveStringRedisTemplate redis, AuditProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    public Mono<Void> append(AuditEvent event) {
        return Mono.defer(() -> {
            AuditRedisScripts.validate(properties, event);
            return redis.execute(AuditRedisScripts.APPEND, List.of(key()), List.of(AuditJson.encode(event), String.valueOf(properties.getMaxPending())))
                .singleOrEmpty().switchIfEmpty(Mono.error(AuditRedisScripts.unavailable())).then();
        });
    }

    public Flux<Pending> pending() {
        return redis.execute(AuditRedisScripts.PENDING, List.of(key()), List.of()).next().flatMapMany(values -> {
            List<Pending> result = new ArrayList<>();
            for (int i = 0; i + 1 < values.size(); i += 2)
                result.add(new Pending(text(values.get(i)), AuditJson.decode(text(values.get(i + 1)))));
            return Flux.fromIterable(result);
        });
    }

    public Mono<Void> remove(String id) {
        return redis.execute(AuditRedisScripts.REMOVE, List.of(key()), List.of(id)).then();
    }

    public String key() {
        return AuditRedisScripts.key(properties.getSource());
    }

    private String text(Object value) {
        return value instanceof byte[] bytes ? new String(bytes, java.nio.charset.StandardCharsets.UTF_8) : String.valueOf(value);
    }

    public record Pending(String id, AuditEvent event) {
    }
}
