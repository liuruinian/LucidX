package com.lucidx.common.audit.redis;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import reactor.core.publisher.Mono;

import org.springframework.web.reactive.function.client.WebClient;

public class HttpAuditDelivery implements AuditDelivery {
	private final WebClient client;

	private final AuditProperties properties;

	public HttpAuditDelivery(WebClient.Builder builder, AuditProperties properties) {
		this.client = builder.baseUrl(properties.getBaseUrl()).build();
		this.properties = properties;
	}

	@Override
	public Mono<Void> confirm(AuditEvent event) {
		return confirmBatch(List.of(event))
			.flatMap(ids -> ids.contains(event.eventId()) ? Mono.empty() : Mono.error(failed()));
	}

	@Override
	public Mono<List<String>> confirmBatch(List<AuditEvent> events) {
		return Mono.defer(() -> {
			if (events.isEmpty() || events.size() > 50 || events.stream().anyMatch(event -> event
					.source() != this.properties.getSource())) {
				return Mono.error(new IllegalArgumentException("审计批次或来源无效"));
			}
			if (this.properties.getInternalToken() == null || this.properties.getInternalToken().isBlank()) {
				return Mono.error(failed());
			}
			Set<String> expected = new HashSet<String>();
			events.forEach(event -> expected.add(event.eventId()));
			if (expected.size() != events.size()) {
				return Mono.error(new IllegalArgumentException("同一批次不能重复投递同一个事件"));
			}

			return this.client.post()
				.uri("/internal/system/audit/" + this.properties.getSource().name())
				.header("X-Lx-Internal-Token", this.properties.getInternalToken())
				.bodyValue(events)
				.retrieve()
				.bodyToMono(Receipt.class)
				.timeout(Duration.ofSeconds(5))
				.switchIfEmpty(Mono.error(failed()))
				.map(result -> {
					List<String> ids = result.data();
					if (!Integer.valueOf(0).equals(result.code()) || ids == null || ids.isEmpty()
						|| ids.size() != new HashSet<>(ids).size() || !expected.containsAll(ids)) {
						throw failed();
					}
					return List.copyOf(ids);
				});
		});
	}

	private ServiceException failed() {
		return new ServiceException(ErrorCode.REMOTE_CALL_FAILED, "审计汇聚未返回有效确认，事件保留");
	}

	private record Receipt(Integer code, String msg, List<String> data, String traceId) {
	}
}
