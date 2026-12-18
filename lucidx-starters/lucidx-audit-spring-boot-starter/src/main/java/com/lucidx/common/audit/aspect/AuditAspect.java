package com.lucidx.common.audit.aspect;

import com.lucidx.common.audit.*;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 外层事务模板不依赖切面与业务事务的 Advisor 排序；成功审计落库失败必须回滚业务。
 */
@Aspect
public class AuditAspect {
    private static final Logger log = LoggerFactory.getLogger(AuditAspect.class);
    private final AuditEventSink sink;
    private final AuditActorProvider actors;
    private final Clock clock;
    private final TransactionTemplate required;
    private final TransactionTemplate failure;

    public AuditAspect(PlatformTransactionManager transactions, AuditEventSink sink, AuditActorProvider actors, Clock clock) {
        this.sink = sink;
        this.actors = actors;
        this.clock = clock;
        required = new TransactionTemplate(transactions);
        failure = new TransactionTemplate(transactions);
        failure.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Around("@annotation(action)")
    public Object record(ProceedingJoinPoint invocation, Audited action) throws Throwable {
        AuditActor actor = actors.currentActor();
        String id = UUID.randomUUID().toString();
        Instant occurred = Instant.now(clock);
        long started = System.nanoTime();
        AtomicBoolean businessCompleted = new AtomicBoolean();
        try {
            return required.execute(status -> {
                Object result;
                try {
                    result = invocation.proceed();
                } catch (Throwable error) {
                    throw new BusinessFailure(error);
                }
                businessCompleted.set(true);
                sink.append(event(id, actor, action, invocation.getArgs(), result, occurred,
                    AuditEvent.Outcome.SUCCESS, null, started));
                return result;
            });
        } catch (BusinessFailure error) {
            try {
                failure.executeWithoutResult(status -> sink.append(event(id, actor, action, invocation.getArgs(), null,
                    occurred, AuditEvent.Outcome.FAILURE, error.getCause(), started)));
            } catch (RuntimeException auditError) {
                log.error("AUDIT_FAILURE_OUTBOX_FAILED operation={} eventId={} errorType={}", action.operation(), id, auditError.getClass().getSimpleName());
            }
            throw error.getCause();
        } catch (RuntimeException error) {
            log.error("AUDIT_TRANSACTION_FAILED operation={} eventId={} businessCompleted={} errorType={}",
                action.operation(), id, businessCompleted.get(), error.getClass().getSimpleName());
            throw error;
        }
    }

    private AuditEvent event(String id, AuditActor actor, Audited action, Object[] args, Object result,
                             Instant occurred, AuditEvent.Outcome outcome, Throwable error, long started) {
        String target = identifier(action.fromResult() ? result
            : (action.targetIndex() >= 0 && action.targetIndex() < args.length ? args[action.targetIndex()] : null), action.targetProperty());
        Long tenant = actor.tenantId();
        if (action.tenantFromTarget() && target != null) {
            try {
                tenant = Long.valueOf(target);
            } catch (NumberFormatException ignored) {
                tenant = actor.tenantId();
            }
        }
        var metadata = new LinkedHashMap<String, String>();
        metadata.put("durationMs", String.valueOf(Math.max(0, (System.nanoTime() - started) / 1_000_000)));
        if (action.countResult() && result instanceof Number number) metadata.put("count", String.valueOf(Math.max(0, number.longValue())));
        if (error != null) {
            String type = error.getClass().getSimpleName();
            metadata.put("errorType", type.isEmpty() ? "Exception" : type);
        }
        return new AuditEvent(id, AuditEvent.Source.SYSTEM, tenant, actor.kind(), actor.actorId(), actor.actingBy(),
            action.operation(), action.targetType(), target, outcome, occurred, AuditEvent.trace(actor.traceId()), metadata);
    }

    private String identifier(Object value, String property) {
        if (value == null) return null;
        if (value instanceof Number number) return number.longValue() > 0 ? String.valueOf(number.longValue()) : null;
        if (value instanceof String text) return AuditEvent.positiveId(text) ? text : null;
        if (property == null || !property.matches("[a-zA-Z][a-zA-Z0-9]{0,31}")) return null;
        try {
            try {
                return identifier(value.getClass().getMethod(property).invoke(value), "");
            } catch (NoSuchMethodException ignored) {
                String getter = "get" + Character.toUpperCase(property.charAt(0)) + property.substring(1);
                return identifier(value.getClass().getMethod(getter).invoke(value), "");
            }
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static final class BusinessFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private BusinessFailure(Throwable cause) {
            super(cause);
        }
    }
}
