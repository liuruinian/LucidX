package com.lucidx.common.notify;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.test.support.container.LxPostgresContainer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
class NotificationOutboxIntegrationTest {
	private final UUID id = UUID.randomUUID();

	private final Notice event = Notice.inbox(this.id, 12, 18, "新消息", "测试");

	private JdbcTemplate sql;

	private DataSourceTransactionManager transactions;

	private NoticePublisher publisher;

	@BeforeEach
	void setup() {
		SimpleDriverDataSource database = new SimpleDriverDataSource(
			new org.postgresql.Driver(),
			LxPostgresContainer.jdbcUrl(),
			LxPostgresContainer.username(),
			LxPostgresContainer.password()
		);
		this.sql = new JdbcTemplate(database);
		Flyway.configure().dataSource(database).locations("classpath:db/notification").load().migrate();
		this.transactions = new DataSourceTransactionManager(database);
		this.publisher = new JdbcNoticePublisher(this.sql, this.transactions);
		TenantContextHolder.set(LxTenant.of(12L, "test", IsolationMode.ROW, 1));
	}

	@AfterEach
	void cleanup() {
		TenantContextHolder.clear();
		this.sql.update("delete from lx_notify_inbox where delivery_id = ?", this.id);
		this.sql.update("delete from lx_notify_receipt where delivery_id = ?", this.id);
		this.sql.update("delete from lx_notify_outbox where delivery_id = ?", this.id);
	}

	@Test
	void requiresTheRecipientTenantAndJoinsTheCallerTransaction() {
		TransactionTemplate transaction = new TransactionTemplate(this.transactions);
		transaction.executeWithoutResult(status -> {
			this.publisher.enqueue(this.event);
			status.setRollbackOnly();
		});

		assertThat(count("lx_notify_outbox")).isZero();
		Notice foreign = Notice.inbox(this.id, 13, 18, "其他租户", "内容");
		assertThatThrownBy(() -> this.publisher.enqueue(foreign)).isInstanceOf(ServiceException.class);
		TenantContextHolder.set(LxTenant.platformWide(12L, "platform", 1));
		assertThatThrownBy(() -> this.publisher.enqueue(this.event)).isInstanceOf(ServiceException.class);
		TenantContextHolder.clear();
		assertThatThrownBy(() -> this.publisher.enqueue(this.event)).isInstanceOf(ServiceException.class);
		assertThat(count("lx_notify_outbox")).isZero();
	}

	@Test
	void twoConsumersAndReplaysLeaveOneReceiptAndOneInboxRow() throws Exception {
		this.publisher.enqueue(this.event);
		this.publisher.enqueue(this.event);
		Notice duplicate = Notice.inbox(this.id, 12, 18, "标题不同", "冲突");
		assertThatThrownBy(() -> this.publisher.enqueue(duplicate)).isInstanceOf(ServiceException.class);
		TenantContextHolder.clear();

		consumeConcurrently(List.of());
		assertThat(worker(List.of()).dispatch(10)).isZero();

		assertThat(state()).isEqualTo("DELIVERED");
		assertThat(count("lx_notify_inbox")).isOne();
		assertThat(count("lx_notify_receipt")).isOne();
		assertThat(this.sql.queryForObject("select owner_user_id from lx_notify_inbox where delivery_id = ?",
				Long.class, this.id))
			.isEqualTo(this.event.recipientId());
	}

	@Test
	void retriesOnlyAnUnacceptedAttemptAfterBackoffAndNeverReplaysAReceipt() throws Exception {
		AtomicInteger attempts = new AtomicInteger();
		NotificationTransport sender = transport(() -> attempts.incrementAndGet() == 1
				? DeliveryResult.RETRYABLE : DeliveryResult.ACCEPTED);
		this.publisher.enqueue(webhook());
		NotificationDispatcher dispatcher = worker(List.of(sender));

		assertThat(dispatcher.dispatch(1)).isOne();
		assertThat(dispatcher.dispatch(1)).isZero();
		assertThat(state()).isEqualTo("READY");
		assertThat(count("lx_notify_receipt")).isZero();
		due();
		consumeConcurrently(List.of(sender));
		this.publisher.enqueue(webhook());

		assertThat(dispatcher.dispatch(1)).isZero();
		assertThat(attempts).hasValue(2);
		assertThat(count("lx_notify_receipt")).isOne();
		assertThat(count("lx_notify_inbox")).isZero();
	}

	@Test
	void stopsAtTheRetryBudgetAndQuarantinesIndeterminateOutcomes() {
		this.publisher.enqueue(webhook());
		NotificationDispatcher worker = worker(List.of(transport(() -> DeliveryResult.RETRYABLE)));

		for (int index = 0; index < 3; index++) {
			due();
			assertThat(worker.dispatch(1)).isOne();
		}
		assertThat(state()).isEqualTo("DEAD");
		assertThat(worker.dispatch(1)).isZero();

		this.sql.update("update lx_notify_outbox set attempts = 0, state = 'READY' where delivery_id = ?", this.id);
		due();
		NotificationDispatcher uncertain = worker(List.of(transport(() -> {
			throw new IllegalStateException("transport lost acknowledgement");
		})));
		uncertain.dispatch(1);
		assertThat(state()).isEqualTo("DEAD");
		assertThat(count("lx_notify_receipt")).isZero();
	}

	@Test
	void aWorkerWithoutTheConfiguredChannelDoesNotQuarantineAnotherWorkersJob() {
		this.publisher.enqueue(webhook());

		assertThat(worker(List.of()).dispatch(10)).isZero();
		assertThat(this.sql.queryForObject(
			"select attempts from lx_notify_outbox where delivery_id = ?", Integer.class, this.id
		)).isZero();

		NotificationDispatcher capable = worker(List.of(transport(() -> DeliveryResult.ACCEPTED)));
		assertThat(capable.dispatch(10)).isOne();
		assertThat(capable.dispatch(10)).isZero();
	}

	@Test
	void neverResendsAfterLosingTheLeaseToAnExternalChannel() {
		this.publisher.enqueue(webhook());
		this.sql.update("""
			update lx_notify_outbox set state = 'SENDING', lease_id = ?, available_at = now() - interval '1 minute'
			where delivery_id = ?
			""", UUID.randomUUID(), this.id);
		AtomicInteger sent = new AtomicInteger();
		NotificationDispatcher dispatcher = worker(List.of(transport(() -> {
			sent.incrementAndGet();
			return DeliveryResult.ACCEPTED;
		})));

		dispatcher.dispatch(2);

		assertThat(sent).hasValue(0);
		assertThat(state()).isEqualTo("DEAD");
		assertThat(count("lx_notify_receipt")).isZero();
	}

	private void consumeConcurrently(List<NotificationTransport> transports) throws Exception {
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<Integer> first = executor.submit(() -> worker(transports).dispatch(1));
			Future<Integer> secondValue = executor.submit(() -> worker(transports).dispatch(1));

			assertThat(first.get(10, TimeUnit.SECONDS) + secondValue.get(10, TimeUnit.SECONDS)).isOne();
		}
	}

	private NotificationDispatcher worker(List<NotificationTransport> transports) {
		return new JdbcNotificationDispatcher(this.sql, this.transactions, transports, 3);
	}

	private NotificationTransport transport(java.util.function.Supplier<DeliveryResult> action) {
		return new NotificationTransport() {
			@Override
			public Channel channel() {
				return Channel.WEBHOOK;
			}

			@Override
			public DeliveryResult deliver(Notice notice) {
				assertThat(notice).isEqualTo(webhook());
				return action.get();
			}
		};
	}

	private Notice webhook() {
		return new Notice(this.id, 12, 18, Channel.WEBHOOK, null, "通知", "内容");
	}

	private String state() {
		return this.sql.queryForObject("select state from lx_notify_outbox where delivery_id = ?",
				String.class, this.id);
	}

	private int count(String table) {
		return this.sql.queryForObject("select count(*) from " + table + " where delivery_id = ?",
				Integer.class, this.id);
	}

	private void due() {
		this.sql.update("update lx_notify_outbox set available_at = now() - interval '1 second' where delivery_id = ?",
				this.id);
	}
}
