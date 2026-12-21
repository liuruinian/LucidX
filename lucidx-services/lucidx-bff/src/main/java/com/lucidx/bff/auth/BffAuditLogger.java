package com.lucidx.bff.auth;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.audit.redis.ReactiveAuditQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import org.springframework.stereotype.Component;

@Component
public class BffAuditLogger {
	private static final Logger log = LoggerFactory.getLogger("LUCIDX_AUTH_AUDIT");

	private final ReactiveAuditQueue queue;

	public BffAuditLogger(ReactiveAuditQueue queue) {
		this.queue = queue;
	}

	public Mono<Void> persist(
		String event, Long tenantId, String tenantCode, String username,
		String userId, String ip, String userAgent, String result, String traceId
	) {
		Map<String, String> metadata = new LinkedHashMap<>();
		metadata.put("subjectHash", subjectHash(tenantCode, username));
		metadata.put("tenantCodeHash", AuditJson.hash(tenantCode));
		metadata.put("ipHash", AuditJson.hash(ip));
		metadata.put("uaHash", AuditJson.hash(userAgent));
		metadata.put("reasonCode", result);

		boolean user = AuditEvent.positiveId(userId);
		AuditEvent audit = new AuditEvent(
			UUID.randomUUID().toString(),
			AuditEvent.Source.BFF,
			tenantId,
			user ? AuditEvent.Kind.USER : AuditEvent.Kind.UNKNOWN,
			user ? userId : null,
			null,
			"bff:" + event.toLowerCase(Locale.ROOT),
			"USER",
			user ? userId : null,
			"SUCCESS".equals(result) ? AuditEvent.Outcome.SUCCESS : AuditEvent.Outcome.FAILURE,
			Instant.now(),
			AuditEvent.trace(traceId),
			metadata
		);
		return this.queue.append(audit)
			.doOnError(error -> log.error("BFF_AUDIT_SOURCE_FAILED event={} errorType={}", event,
				error.getClass().getSimpleName()));
	}

	public void record(
		String event, String tenantCode, String username, String userId,
		String ip, String userAgent, String result, String traceId
	) {
		log.info(
			"AUTH_EVENT event={} subjectHash={} identified={} ipHash={} uaHash={} result={} traceId={}",
			event,
			subjectHash(tenantCode, username),
			AuditEvent.positiveId(userId),
			AuditJson.hash(ip),
			AuditJson.hash(userAgent),
			result,
			AuditEvent.trace(traceId)
		);
	}

	private String subjectHash(String tenantCode, String username) {
		String tenant = tenantCode == null ? "" : tenantCode;
		String name = username == null ? "" : username;
		return AuditJson.hash(tenant + "|" + name);
	}
}
