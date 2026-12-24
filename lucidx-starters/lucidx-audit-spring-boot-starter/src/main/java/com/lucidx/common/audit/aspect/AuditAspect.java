package com.lucidx.common.audit.aspect;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.lucidx.common.audit.AuditActor;
import com.lucidx.common.audit.AuditActorProvider;
import com.lucidx.common.audit.AuditArchivePolicy;
import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditEventSink;
import com.lucidx.common.audit.AuditFailurePolicy;
import com.lucidx.common.audit.Audited;
import com.lucidx.common.audit.property.AuditProperties;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 外层事务模板不依赖切面与业务事务的 Advisor 排序；成功审计落库失败必须回滚业务。
 */
@Aspect
public class AuditAspect {
	private static final Logger log = LoggerFactory.getLogger(AuditAspect.class);
	private final AuditEventSink sink;
	private final AuditActorProvider actors;
	private final AuditProperties properties;
	private final Clock clock;
	private final TransactionTemplate required;
	private final TransactionTemplate failure;

	public AuditAspect(PlatformTransactionManager transactions, AuditEventSink sink,
			AuditActorProvider actors, Clock clock) {
		this(transactions, sink, actors, clock, new AuditProperties());
	}

	public AuditAspect(PlatformTransactionManager transactions, AuditEventSink sink,
			AuditActorProvider actors, Clock clock, AuditProperties properties) {
		this.sink = sink;
		this.actors = actors;
		this.properties = properties;
		this.clock = clock;
		this.required = new TransactionTemplate(transactions);
		this.failure = new TransactionTemplate(transactions);
		this.failure.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	@Around("@annotation(action)")
	public Object record(ProceedingJoinPoint invocation, Audited action) throws Throwable {
		AuditActor actor = this.actors.currentActor();
		String id = UUID.randomUUID().toString();
		Instant occurred = Instant.now(this.clock);
		long started = System.nanoTime();
		Policy policy = policy(action);
		if (!sampled(id, policy.sampleRate())) {
			return invocation.proceed();
		}
		if (policy.failurePolicy() == AuditFailurePolicy.FAIL_OPEN) {
			return recordFailOpen(invocation, action, actor, id, occurred, started, policy);
		}
		return recordFailClosed(invocation, action, actor, id, occurred, started, policy);
	}

	private Object recordFailClosed(ProceedingJoinPoint invocation, Audited action, AuditActor actor,
			String id, Instant occurred, long started, Policy policy) throws Throwable {
		AtomicBoolean businessCompleted = new AtomicBoolean();
		try {
			return this.required.execute(status -> {
				Object result;
				try {
					result = invocation.proceed();
				}
				catch (Throwable error) {
					throw new BusinessFailure(error);
				}
				businessCompleted.set(true);
				this.sink.append(event(id, actor, action, invocation.getArgs(), result, occurred,
					AuditEvent.Outcome.SUCCESS, null, started, policy));
				return result;
			});
		}
		catch (BusinessFailure error) {
			try {
				this.failure.executeWithoutResult(status -> this.sink
						.append(event(id, actor, action, invocation.getArgs(), null,
					occurred, AuditEvent.Outcome.FAILURE, error.getCause(), started, policy)));
			}
			catch (RuntimeException auditError) {
				log.error("AUDIT_FAILURE_OUTBOX_FAILED operation={} eventId={} errorType={}", action.operation(),
						id, auditError.getClass().getSimpleName());
			}
			throw error.getCause();
		}
		catch (RuntimeException error) {
			log.error("AUDIT_TRANSACTION_FAILED operation={} eventId={} businessCompleted={} errorType={}",
				action.operation(), id, businessCompleted.get(), error.getClass().getSimpleName());
			throw error;
		}
	}

	private Object recordFailOpen(ProceedingJoinPoint invocation, Audited action, AuditActor actor,
			String id, Instant occurred, long started, Policy policy) throws Throwable {
		try {
			Object result = invocation.proceed();
			try {
				this.failure.executeWithoutResult(status -> this.sink
						.append(event(id, actor, action, invocation.getArgs(), result,
					occurred, AuditEvent.Outcome.SUCCESS, null, started, policy)));
			}
			catch (RuntimeException auditError) {
				log.error("AUDIT_FAIL_OPEN_FAILED operation={} eventId={} errorType={}", action.operation(),
					id, auditError.getClass().getSimpleName());
			}
			return result;
		}
		catch (Throwable businessError) {
			try {
				this.failure.executeWithoutResult(status -> this.sink
						.append(event(id, actor, action, invocation.getArgs(), null,
					occurred, AuditEvent.Outcome.FAILURE, businessError, started, policy)));
			}
			catch (RuntimeException auditError) {
				log.error("AUDIT_FAIL_OPEN_FAILURE_OUTBOX_FAILED operation={} eventId={} errorType={}",
					action.operation(), id, auditError.getClass().getSimpleName());
			}
			throw businessError;
		}
	}

	private Policy policy(Audited action) {
		int sampleRate = this.properties.getSampleRates()
			.getOrDefault(action.operation(), action.sampleRate());
		int retentionDays = this.properties.getOperationRetentionDays()
			.getOrDefault(action.operation(), action.retentionDays() > 0 ? action.retentionDays()
				: this.properties.getRetentionDays());
		AuditFailurePolicy failurePolicy = this.properties.getFailurePolicies()
			.getOrDefault(action.operation(), action.failurePolicy());
		AuditArchivePolicy archivePolicy = this.properties.getArchivePolicies()
			.getOrDefault(action.operation(), action.archivePolicy());
		if (sampleRate < 0 || sampleRate > 100) {
			throw new IllegalArgumentException("审计采样率必须为 0 至 100");
		}
		if (retentionDays < 1 || retentionDays > 3650) {
			throw new IllegalArgumentException("审计保留期必须为 1 至 3650 天");
		}
		return new Policy(sampleRate, retentionDays, failurePolicy, archivePolicy);
	}

	private static boolean sampled(String eventId, int sampleRate) {
		if (sampleRate >= 100) {
			return true;
		}
		if (sampleRate <= 0) {
			return false;
		}
		return Math.floorMod(UUID.fromString(eventId).hashCode(), 100) < sampleRate;
	}

	private AuditEvent event(String id, AuditActor actor, Audited action, Object[] args, Object result,
			Instant occurred, AuditEvent.Outcome outcome, Throwable error, long started, Policy policy) {
		String target = identifier(action.fromResult() ? result
			: (action.targetIndex() >= 0 && action.targetIndex() < args.length ? args[action.targetIndex()] : null),
				action.targetProperty());
		Long tenant = actor.tenantId();
		if (action.tenantFromTarget() && target != null) {
			try {
				tenant = Long.valueOf(target);
			}
			catch (NumberFormatException ignored) {
				tenant = actor.tenantId();
			}
		}
		Map<String, String> metadata = new LinkedHashMap<String, String>();
		metadata.put("durationMs", String.valueOf(Math.max(0, (System.nanoTime() - started) / 1_000_000)));
		metadata.put("sampleRate", String.valueOf(policy.sampleRate()));
		metadata.put("retentionDays", String.valueOf(policy.retentionDays()));
		metadata.put("archivePolicy", policy.archivePolicy().name());
		if (action.countResult() && result instanceof Number number) {
			metadata.put("count", String.valueOf(Math.max(0, number.longValue())));
		}
		if (error != null) {
			String type = error.getClass().getSimpleName();
			metadata.put("errorType", type.isEmpty() ? "Exception" : type);
		}
		return new AuditEvent(id, AuditEvent.Source.SYSTEM, tenant, actor.kind(), actor.actorId(), actor.actingBy(),
			action.operation(), action.targetType(), target, outcome, occurred, AuditEvent.trace(actor.traceId()),
					metadata);
	}

	private @Nullable String identifier(@Nullable Object value, String property) {
		if (value == null) {
			return null;
		}
		if (value instanceof Number number) {
			return number.longValue() > 0 ? String.valueOf(number.longValue()) : null;
		}
		if (value instanceof String text) {
			return AuditEvent.positiveId(text) ? text : null;
		}
		if (property == null || !property.matches("[a-zA-Z][a-zA-Z0-9]{0,31}")) {
			return null;
		}
		try {
			try {
				return identifier(value.getClass().getMethod(property).invoke(value), "");
			}
			catch (NoSuchMethodException ignored) {
				String getter = "get" + Character.toUpperCase(property.charAt(0)) + property.substring(1);
				return identifier(value.getClass().getMethod(getter).invoke(value), "");
			}
		}
		catch (ReflectiveOperationException ignored) {
			return null;
		}
	}

	private record Policy(int sampleRate, int retentionDays, AuditFailurePolicy failurePolicy,
			AuditArchivePolicy archivePolicy) {
	}

	private static final class BusinessFailure extends RuntimeException {
		private static final long serialVersionUID = 1L;

		private BusinessFailure(Throwable cause) {
			super(cause);
		}
	}
}
