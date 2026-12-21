package com.lucidx.common.audit.redis;
import java.util.List;

import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import com.lucidx.common.audit.AuditEvent;

@FunctionalInterface
public interface AuditDelivery {
    Mono<Void> confirm(AuditEvent event);

    /** 旧的单条投递实现逐条返回明确确认的 ID。批量实现可以覆盖以合并网络往返。 */
    default Mono<List<String>> confirmBatch(List<AuditEvent> events) {
        return Flux.fromIterable(events)
            .concatMap(event -> confirm(event)
                .thenReturn(event.eventId())
                .onErrorResume(failure -> {
                    LoggerFactory.getLogger(AuditDelivery.class)
                        .error("AUDIT_ITEM_FAILED source={} errorType={}", event.source(), failure.getClass().getSimpleName());
                    return Mono.empty();
                }))
            .collectList();
    }
}
