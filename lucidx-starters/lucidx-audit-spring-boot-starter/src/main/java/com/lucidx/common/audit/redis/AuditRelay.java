package com.lucidx.common.audit.redis;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 至少一次投递，只有确切 ACK 才清理；断线、拒绝、ACK 丢失都保留条目待重试。
 */
public class AuditRelay {
    private static final Logger log = LoggerFactory.getLogger(AuditRelay.class);
    private final ReactiveAuditQueue queue;
    private final AuditDelivery delivery;
    private final AtomicBoolean running = new AtomicBoolean();

    public AuditRelay(ReactiveAuditQueue queue, AuditDelivery delivery) {
        this.queue = queue;
        this.delivery = delivery;
    }

    public Mono<Integer> drain() {
        return Mono.defer(() -> {
            if (!running.compareAndSet(false, true)) return Mono.just(0);
            return queue.pending().concatMap(pending -> delivery.confirm(pending.event()).then(queue.remove(pending.id())).thenReturn(1)
                    .onErrorResume(error -> {
                        log.error("AUDIT_DELIVERY_FAILED source={} eventId={} errorType={}", pending.event().source(), pending.event().eventId(), error.getClass().getSimpleName());
                        return Mono.just(0);
                    })).reduce(0, Integer::sum)
                .doOnError(error -> log.error("AUDIT_SOURCE_READ_FAILED errorType={}", error.getClass().getSimpleName()))
                .doFinally(signal -> running.set(false));
        });
    }
}
