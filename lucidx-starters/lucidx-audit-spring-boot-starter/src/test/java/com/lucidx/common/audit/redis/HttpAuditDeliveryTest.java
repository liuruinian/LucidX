package com.lucidx.common.audit.redis;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.property.AuditProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("审计 HTTP 确认投递")
class HttpAuditDeliveryTest {

    private static final String EVENT_ID = "8f4b5e8e-2c6d-4ad4-9f4c-5b1f0d2a8c11";

    private static AuditProperties properties() {
        AuditProperties properties = new AuditProperties();
        properties.setSource(AuditEvent.Source.BFF);
        properties.setBaseUrl("http://system.test");
        properties.setInternalToken("internal-secret");
        return properties;
    }

    private static WebClient.Builder builder(
        java.util.function.Function<ClientRequest, Mono<ClientResponse>> exchange) {
        return WebClient.builder().exchangeFunction(exchange::apply);
    }

    private static ClientResponse json(HttpStatus status, String body) {
        return ClientResponse.create(status)
            .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
            .body(body)
            .build();
    }

    private static AuditEvent event() {
        return new AuditEvent(EVENT_ID, AuditEvent.Source.BFF, 8L, AuditEvent.Kind.USER, "1001", null,
            "bff:login", "USER", "1001", AuditEvent.Outcome.SUCCESS, Instant.parse("2026-12-18T09:30:00Z"),
            null, Map.of("reasonCode", "SUCCESS"));
    }

    @Test
    @DisplayName("仅中心明确确认包含事件 ID 时才视为 ACK，并携带内部令牌")
    void shouldConfirmOnlyWhenResponseAcknowledgesEventId() {
        AtomicReference<ClientRequest> captured = new AtomicReference<>();
        AuditProperties properties = properties();
        HttpAuditDelivery delivery = new HttpAuditDelivery(builder(request -> {
            captured.set(request);
            return Mono.just(json(HttpStatus.OK, "{\"code\":0,\"msg\":\"ok\",\"data\":[\""
                + EVENT_ID + "\"]}"));
        }), properties);

        delivery.confirm(event()).block();

        assertThat(captured.get().method().name()).isEqualTo("POST");
        assertThat(captured.get().url().getPath()).isEqualTo("/internal/system/audit/BFF");
        assertThat(captured.get().headers().getFirst("X-Lx-Internal-Token")).isEqualTo("internal-secret");
    }

    @Test
    void httpDeliveryUsesOneRequestAndRejectsUnrelatedOrDuplicateReceipts() {
        var second = new AuditEvent("9f4b5e8e-2c6d-4ad4-9f4c-5b1f0d2a8c11", AuditEvent.Source.BFF, 8L,
            AuditEvent.Kind.USER, "1001", null, "bff:logout", "USER", "1001", AuditEvent.Outcome.SUCCESS,
            Instant.parse("2026-12-18T09:35:00Z"), null, Map.of());
        var batch = List.of(event(), second);
        var requests = new AtomicInteger();
        var ack = new AtomicReference<>(EVENT_ID + "\",\"" + second.eventId());
        var delivery = new HttpAuditDelivery(builder(request -> {
            requests.incrementAndGet();
            var response = "{\"code\":0,\"data\":[\"" + ack.get() + "\"]}";
            return Mono.just(json(HttpStatus.OK, response));
        }), properties());

        assertThat(delivery.confirmBatch(batch).block()).containsExactly(EVENT_ID, second.eventId());
        assertThat(requests).hasValue(1);
        ack.set(EVENT_ID + "\",\"other");
        assertThatThrownBy(() -> delivery.confirmBatch(batch).block()).hasMessageContaining("有效确认");
        ack.set(EVENT_ID + "\",\"" + EVENT_ID);
        assertThatThrownBy(() -> delivery.confirmBatch(batch).block()).hasMessageContaining("有效确认");
        assertThatThrownBy(() -> delivery.confirmBatch(List.of()).block()).isInstanceOf(IllegalArgumentException.class);
        assertThat(requests).hasValue(3);
    }

    @Test
    @DisplayName("缺少内部令牌、返回失败响应或未确认事件 ID 都失败关闭并保留事件")
    void shouldFailClosedOnMissingTokenOrUnconfirmedResponse() {
        AuditEvent event = event();
        AuditProperties missingToken = properties();
        missingToken.setInternalToken("");
        AtomicInteger requests = new AtomicInteger();
        HttpAuditDelivery noToken = new HttpAuditDelivery(builder(request -> {
            requests.incrementAndGet();
            return Mono.just(json(HttpStatus.OK, "{\"code\":0,\"data\":[\"" + EVENT_ID + "\"]}"));
        }), missingToken);
        assertThatThrownBy(() -> noToken.confirm(event).block())
            .hasMessageContaining("有效确认");
        assertThat(requests).hasValue(0);

        HttpAuditDelivery missingAck = new HttpAuditDelivery(builder(request ->
            Mono.just(json(HttpStatus.OK, "{\"code\":0,\"msg\":\"ok\",\"data\":[\"other\"]}"))), properties());
        assertThatThrownBy(() -> missingAck.confirm(event).block())
            .hasMessageContaining("有效确认");

        HttpAuditDelivery failedEnvelope = new HttpAuditDelivery(builder(request ->
            Mono.just(json(HttpStatus.OK, "{\"code\":5000,\"msg\":\"failed\",\"data\":[\"" + EVENT_ID + "\"]}"))), properties());
        assertThatThrownBy(() -> failedEnvelope.confirm(event).block())
            .hasMessageContaining("有效确认");

        HttpAuditDelivery serverError = new HttpAuditDelivery(builder(request ->
            Mono.just(json(HttpStatus.INTERNAL_SERVER_ERROR, "{}"))), properties());
        assertThatThrownBy(() -> serverError.confirm(event).block())
            .isInstanceOf(RuntimeException.class);
    }
}
