package com.lucidx.common.audit;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.lucidx.common.audit.aspect.AuditAspect;
import com.lucidx.common.audit.property.AuditProperties;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("事务审计切面")
public class AuditAspectTest {

	private RecordingTransactions transactions;
	private List<AuditEvent> sent;
	private AuditAspect aspect;
	private AuditActor actor;

	@BeforeEach
	void setUp() {
		this.transactions = new RecordingTransactions();
		this.sent = new ArrayList<>();
		this.actor = new AuditActor(8L, AuditEvent.Kind.USER, "1001", "2002", "4bf92f3577b34da6a3ce929d0e0e4736");
		this.aspect = new AuditAspect(this.transactions, this.sent::add, () -> this.actor,
			Clock.fixed(Instant.parse("2026-12-18T09:30:00Z"), ZoneOffset.UTC));
	}

	@Test
	@DisplayName("成功操作：业务与成功事件同事务提交，提取返回主键和耗时")
	void successShouldCommitBusinessAndEventTogether() throws Throwable {
		ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
		when(invocation.proceed()).thenReturn(3100L);
		when(invocation.getArgs()).thenReturn(new Object[]{3L});

		Object result = this.aspect.record(invocation, Sample.create());

		assertThat(result).isEqualTo(3100L);
		assertThat(this.transactions.begins).isEqualTo(1);
		assertThat(this.transactions.commits).isEqualTo(1);
		assertThat(this.transactions.rollbacks).isZero();
		assertThat(this.sent).hasSize(1);
		AuditEvent event = this.sent.get(0);
		assertThat(event.source()).isEqualTo(AuditEvent.Source.SYSTEM);
		assertThat(event.outcome()).isEqualTo(AuditEvent.Outcome.SUCCESS);
		assertThat(event.operation()).isEqualTo("system:user:create");
		assertThat(event.targetType()).isEqualTo("USER");
		assertThat(event.targetId()).isEqualTo("3100");
		assertThat(event.tenantId()).isEqualTo(8L);
		assertThat(event.actorId()).isEqualTo("1001");
		assertThat(event.actingBy()).isEqualTo("2002");
		assertThat(event.traceId()).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
		assertThat(event.metadata()).containsKey("durationMs").doesNotContainKey("count");
	}

	@Test
	@DisplayName("业务失败：主事务回滚，失败事件在独立事务提交后原样抛出业务异常")
	void businessFailureShouldRollbackAndRecordInNewTransaction() throws Throwable {
		ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
		IllegalStateException businessError = new IllegalStateException("duplicate user");
		when(invocation.proceed()).thenThrow(businessError);
		when(invocation.getArgs()).thenReturn(new Object[]{3100L});

		assertThatThrownBy(() -> this.aspect.record(invocation, Sample.delete()))
			.isSameAs(businessError);

		assertThat(this.transactions.begins).isEqualTo(2);
		assertThat(this.transactions.rollbacks).isEqualTo(1);
		assertThat(this.transactions.commits).isEqualTo(1);
		assertThat(this.sent).hasSize(1);
		AuditEvent event = this.sent.get(0);
		assertThat(event.outcome()).isEqualTo(AuditEvent.Outcome.FAILURE);
		assertThat(event.targetId()).isEqualTo("3100");
		assertThat(event.metadata()).containsEntry("errorType", "IllegalStateException");
	}

	@Test
	@DisplayName("成功事件落库失败：业务事务必须回滚，不伪装成成功")
	void sinkFailureOnSuccessShouldRollbackBusiness() throws Throwable {
		AuditAspect failing = new AuditAspect(this.transactions, event -> {
			this.sent.add(event);
			throw new IllegalStateException("outbox unavailable");
		}, () -> this.actor, Clock.systemUTC());
		ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
		when(invocation.proceed()).thenReturn(3100L);
		when(invocation.getArgs()).thenReturn(new Object[]{3L});

		assertThatThrownBy(() -> failing.record(invocation, Sample.create()))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("outbox unavailable");

		assertThat(this.transactions.begins).isEqualTo(1);
		assertThat(this.transactions.commits).isZero();
		assertThat(this.transactions.rollbacks).isEqualTo(1);
		assertThat(this.sent).extracting(AuditEvent::outcome).containsExactly(AuditEvent.Outcome.SUCCESS);
	}

	@Test
	@DisplayName("失败事件也写不进时保留原始业务异常，不覆盖根因")
	void sinkFailureOnBusinessFailureShouldKeepOriginalError() throws Throwable {
		AuditAspect failing = new AuditAspect(this.transactions, event -> {
			if (event.outcome() == AuditEvent.Outcome.FAILURE) {
				throw new IllegalStateException("audit down");
			}
		}, () -> this.actor, Clock.systemUTC());
		ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
		IllegalArgumentException businessError = new IllegalArgumentException("invalid");
		when(invocation.proceed()).thenThrow(businessError);
		when(invocation.getArgs()).thenReturn(new Object[]{3100L});

		assertThatThrownBy(() -> failing.record(invocation, Sample.delete()))
			.isSameAs(businessError);

		assertThat(this.transactions.begins).isEqualTo(2);
		assertThat(this.transactions.rollbacks).isEqualTo(2);
		assertThat(this.transactions.commits).isZero();
	}

	@Test
	@DisplayName("租户取目标主键、数量结果入元数据，属性主键通过 getter 提取")
	void targetExpressionsShouldCoverTenantCountAndProperty() throws Throwable {
		ProceedingJoinPoint tenantInvocation = mock(ProceedingJoinPoint.class);
		when(tenantInvocation.proceed()).thenReturn(2);
		when(tenantInvocation.getArgs()).thenReturn(new Object[]{77L});
		this.aspect.record(tenantInvocation, Sample.grant());

		ProceedingJoinPoint propertyInvocation = mock(ProceedingJoinPoint.class);
		when(propertyInvocation.proceed()).thenReturn(null);
		when(propertyInvocation.getArgs()).thenReturn(new Object[]{new Target(91L)});
		this.aspect.record(propertyInvocation, Sample.property());

		assertThat(this.sent).hasSize(2);
		assertThat(this.sent.get(0).tenantId()).isEqualTo(77L);
		assertThat(this.sent.get(0).targetId()).isEqualTo("77");
		assertThat(this.sent.get(0).metadata()).containsEntry("count", "2");
		assertThat(this.sent.get(1).targetId()).isEqualTo("91");
		assertThat(this.sent.get(1).tenantId()).isEqualTo(8L);
	}

	@Test
	@DisplayName("采样为 0 时只执行读取，不开启审计事务")
	void zeroSamplingShouldSkipAuditTransaction() throws Throwable {
		ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
		when(invocation.proceed()).thenReturn("read-result");
		when(invocation.getArgs()).thenReturn(new Object[]{3100L});

		Object result = this.aspect.record(invocation, Sample.sampledOut());

		assertThat(result).isEqualTo("read-result");
		assertThat(this.transactions.begins).isZero();
		assertThat(this.sent).isEmpty();
	}

	@Test
	@DisplayName("低风险读取审计失败时返回业务结果且只回滚审计事务")
	void failOpenReadShouldReturnBusinessResultWhenAuditFails() throws Throwable {
		AuditAspect failing = new AuditAspect(this.transactions, event -> {
			this.sent.add(event);
			throw new IllegalStateException("audit unavailable");
		}, () -> this.actor, Clock.systemUTC());
		ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
		when(invocation.proceed()).thenReturn("read-result");
		when(invocation.getArgs()).thenReturn(new Object[]{3100L});

		Object result = failing.record(invocation, Sample.failOpenRead());

		assertThat(result).isEqualTo("read-result");
		assertThat(this.transactions.begins).isOne();
		assertThat(this.transactions.commits).isZero();
		assertThat(this.transactions.rollbacks).isOne();
		assertThat(this.sent).hasSize(1);
	}

	@Test
	@DisplayName("高风险读取审计失败时失败关闭")
	void failClosedReadShouldRejectWhenAuditFails() throws Throwable {
		AuditAspect failing = new AuditAspect(this.transactions, event -> {
			throw new IllegalStateException("audit unavailable");
		}, () -> this.actor, Clock.systemUTC());
		ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
		when(invocation.proceed()).thenReturn("read-result");
		when(invocation.getArgs()).thenReturn(new Object[]{3100L});

		assertThatThrownBy(() -> failing.record(invocation, Sample.failClosedRead()))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("audit unavailable");
		assertThat(this.transactions.begins).isOne();
		assertThat(this.transactions.rollbacks).isOne();
	}

	@Test
	@DisplayName("操作级配置可覆盖注解采样率")
	void operationPropertyShouldOverrideAnnotationSampling() throws Throwable {
		AuditProperties properties = new AuditProperties();
		properties.setSampleRates(Map.of("system:user:detail", 0));
		AuditAspect configured = new AuditAspect(this.transactions, this.sent::add, () -> this.actor,
			Clock.systemUTC(), properties);
		ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
		when(invocation.proceed()).thenReturn("read-result");
		when(invocation.getArgs()).thenReturn(new Object[]{3100L});

		Object result = configured.record(invocation, Sample.failOpenRead());

		assertThat(result).isEqualTo("read-result");
		assertThat(this.transactions.begins).isZero();
		assertThat(this.sent).isEmpty();
	}

	@Test
	@DisplayName("审计元数据记录采样率、保留期与归档策略")
	void eventMetadataShouldIncludeResolvedPolicy() throws Throwable {
		ProceedingJoinPoint invocation = mock(ProceedingJoinPoint.class);
		when(invocation.proceed()).thenReturn("read-result");
		when(invocation.getArgs()).thenReturn(new Object[]{3100L});

		this.aspect.record(invocation, Sample.failOpenRead());

		assertThat(this.sent).hasSize(1);
		assertThat(this.sent.get(0).metadata()).containsEntry("sampleRate", "100")
			.containsEntry("retentionDays", "90")
			.containsEntry("archivePolicy", "HASH_CHAIN");
	}

	static class Sample {
		static Audited create() throws NoSuchMethodException {
			return Sample.class.getDeclaredMethod("create", long.class).getAnnotation(Audited.class);
		}

		static Audited delete() throws NoSuchMethodException {
			return Sample.class.getDeclaredMethod("delete", long.class).getAnnotation(Audited.class);
		}

		static Audited grant() throws NoSuchMethodException {
			return Sample.class.getDeclaredMethod("grant", long.class).getAnnotation(Audited.class);
		}

		static Audited property() throws NoSuchMethodException {
			return Sample.class.getDeclaredMethod("property", Target.class).getAnnotation(Audited.class);
		}

		static Audited sampledOut() throws NoSuchMethodException {
			return Sample.class.getDeclaredMethod("sampledOut", long.class).getAnnotation(Audited.class);
		}

		static Audited failOpenRead() throws NoSuchMethodException {
			return Sample.class.getDeclaredMethod("failOpenRead", long.class).getAnnotation(Audited.class);
		}

		static Audited failClosedRead() throws NoSuchMethodException {
			return Sample.class.getDeclaredMethod("failClosedRead", long.class).getAnnotation(Audited.class);
		}

		@Audited(operation = "system:user:create", targetType = "USER", fromResult = true)
		long create(long ignored) {
			return 3100L;
		}

		@Audited(operation = "system:user:delete", targetType = "USER")
		void delete(long id) {
		}

		@Audited(operation = "system:tenant:grant-resources", targetType = "TENANT",
			targetIndex = 0, tenantFromTarget = true, countResult = true)
		int grant(long tenantId) {
			return 2;
		}

		@Audited(operation = "it:property", targetType = "USER", targetProperty = "id")
		void property(Target target) {
		}

		@Audited(operation = "system:user:detail", targetType = "USER", sampleRate = 0,
			failurePolicy = AuditFailurePolicy.FAIL_OPEN, archivePolicy = AuditArchivePolicy.HASH_CHAIN)
		void sampledOut(long id) {
		}

		@Audited(operation = "system:user:detail", targetType = "USER",
			sensitivity = AuditSensitivity.SENSITIVE, failurePolicy = AuditFailurePolicy.FAIL_OPEN,
			archivePolicy = AuditArchivePolicy.HASH_CHAIN)
		void failOpenRead(long id) {
		}

		@Audited(operation = "system:role:grant-view", targetType = "ROLE",
			sensitivity = AuditSensitivity.HIGHLY_SENSITIVE, failurePolicy = AuditFailurePolicy.FAIL_CLOSED,
			archivePolicy = AuditArchivePolicy.HASH_CHAIN)
		void failClosedRead(long id) {
		}
	}

	public static class Target {
		private final long id;

		public Target(long id) {
			this.id = id;
		}

		public long getId() {
			return this.id;
		}
	}

	static class RecordingTransactions implements PlatformTransactionManager {
		int begins;
		int commits;
		int rollbacks;

		@Override
		public TransactionStatus getTransaction(TransactionDefinition definition) {
			this.begins++;
			return new SimpleTransactionStatus();
		}

		@Override
		public void commit(TransactionStatus status) {
			if (status.isRollbackOnly()) {
				this.rollbacks++;
			}
			else {
				this.commits++;
			}
		}

		@Override
		public void rollback(TransactionStatus status) {
			this.rollbacks++;
		}
	}
}
