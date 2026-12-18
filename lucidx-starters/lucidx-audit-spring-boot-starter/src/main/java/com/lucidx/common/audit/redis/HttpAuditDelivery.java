package com.lucidx.common.audit.redis;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.ServiceException;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;

public class HttpAuditDelivery implements AuditDelivery {
    private final WebClient client;
    private final AuditProperties properties;

    public HttpAuditDelivery(WebClient.Builder builder, AuditProperties properties) {
        this.client = builder.baseUrl(properties.getBaseUrl()).build();
        this.properties = properties;
    }

    @Override
    public Mono<Void> confirm(AuditEvent event) {
        return Mono.defer(() -> {
            if (properties.getInternalToken() == null || properties.getInternalToken().isBlank()) return Mono.error(failed());
            return client.post().uri("/internal/system/audit/" + event.source().name())
                .header("X-Lx-Internal-Token", properties.getInternalToken()).bodyValue(List.of(event))
                .retrieve().bodyToMono(new ParameterizedTypeReference<R<List<String>>>() {
                })
                .timeout(Duration.ofSeconds(5)).switchIfEmpty(Mono.error(failed())).flatMap(result -> {
                    if (!result.isSuccess() || result.data() == null || !result.data().contains(event.eventId()))
                        return Mono.error(failed());
                    return Mono.empty();
                });
        });
    }

    private ServiceException failed() {
        return new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "审计汇聚未返回有效确认，事件保留");
    }
}
