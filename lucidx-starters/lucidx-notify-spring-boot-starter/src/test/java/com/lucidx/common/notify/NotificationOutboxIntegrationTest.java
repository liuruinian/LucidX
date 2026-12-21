package com.lucidx.common.notify;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.test.support.container.LxPostgresContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
class NotificationOutboxIntegrationTest {
    private final UUID id = UUID.randomUUID();

    private final Notice event = Notice.inbox(id, 12, 18, "新消息", "测试");

    private JdbcTemplate sql;

    private DataSourceTransactionManager transactions;

    private NoticePublisher publisher;

    @BeforeEach
    void setup() {
        var database = new SimpleDriverDataSource(
            new org.postgresql.Driver(),
            LxPostgresContainer.jdbcUrl(),
            LxPostgresContainer.username(),
            LxPostgresContainer.password()
        );
        sql = new JdbcTemplate(database);
        Flyway.configure().dataSource(database).locations("classpath:db/notification").load().migrate();
        transactions = new DataSourceTransactionManager(database);
        publisher = new JdbcNoticePublisher(sql, transactions);
        TenantContextHolder.set(LxTenant.of(12L, "test", IsolationMode.ROW, 1));
    }

    @AfterEach
    void cleanup() {
        TenantContextHolder.clear();
        sql.update("delete from lx_notify_inbox where delivery_id = ?", id);
        sql.update("delete from lx_notify_receipt where delivery_id = ?", id);
        sql.update("delete from lx_notify_outbox where delivery_id = ?", id);
    }

    @Test
    void requiresTheRecipientTenantAndJoinsTheCallerTransaction() {
        var transaction = new TransactionTemplate(transactions);
        transaction.executeWithoutResult(status -> {
            publisher.enqueue(event);
            status.setRollbackOnly();
        });

        assertThat(count("lx_notify_outbox")).isZero();
        var foreign = Notice.inbox(id, 13, 18, "其他租户", "内容");
        assertThatThrownBy(() -> publisher.enqueue(foreign)).isInstanceOf(ServiceException.class);
        TenantContextHolder.set(LxTenant.platformWide(12L, "platform", 1));
        assertThatThrownBy(() -> publisher.enqueue(event)).isInstanceOf(ServiceException.class);
        TenantContextHolder.clear();
        assertThatThrownBy(() -> publisher.enqueue(event)).isInstanceOf(ServiceException.class);
        assertThat(count("lx_notify_outbox")).isZero();
    }

    @Test
    void twoConsumersAndReplaysLeaveOneReceiptAndOneInboxRow() throws Exception {
        publisher.enqueue(event);
        publisher.enqueue(event);
        var duplicate = Notice.inbox(id, 12, 18, "标题不同", "冲突");
        assertThatThrownBy(() -> publisher.enqueue(duplicate)).isInstanceOf(ServiceException.class);
        TenantContextHolder.clear();

        consumeConcurrently(List.of());
        assertThat(worker(List.of()).dispatch(10)).isZero();

        assertThat(state()).isEqualTo("DELIVERED");
        assertThat(count("lx_notify_inbox")).isOne();
        assertThat(count("lx_notify_receipt")).isOne();
        assertThat(sql.queryForObject("select owner_user_id from lx_notify_inbox where delivery_id = ?", Long.class, id))
            .isEqualTo(event.recipientId());
    }

    @Test
    void retriesOnlyAnUnacceptedAttemptAfterBackoffAndNeverReplaysAReceipt() throws Exception {
        var attempts = new AtomicInteger();
        var sender = transport(() -> attempts.incrementAndGet() == 1 ? DeliveryResult.RETRYABLE : DeliveryResult.ACCEPTED);
        publisher.enqueue(webhook());
        var dispatcher = worker(List.of(sender));

        assertThat(dispatcher.dispatch(1)).isOne();
        assertThat(dispatcher.dispatch(1)).isZero();
        assertThat(state()).isEqualTo("READY");
        assertThat(count("lx_notify_receipt")).isZero();
        due();
        consumeConcurrently(List.of(sender));
        publisher.enqueue(webhook());

        assertThat(dispatcher.dispatch(1)).isZero();
        assertThat(attempts).hasValue(2);
        assertThat(count("lx_notify_receipt")).isOne();
        assertThat(count("lx_notify_inbox")).isZero();
    }

    @Test
    void stopsAtTheRetryBudgetAndQuarantinesIndeterminateOutcomes() {
        publisher.enqueue(webhook());
        var worker = worker(List.of(transport(() -> DeliveryResult.RETRYABLE)));

        for (int i = 0; i < 3; i++) {
            due();
            assertThat(worker.dispatch(1)).isOne();
        }
        assertThat(state()).isEqualTo("DEAD");
        assertThat(worker.dispatch(1)).isZero();

        sql.update("update lx_notify_outbox set attempts = 0, state = 'READY' where delivery_id = ?", id);
        due();
        var uncertain = worker(List.of(transport(() -> {
            throw new IllegalStateException("transport lost acknowledgement");
        })));
        uncertain.dispatch(1);
        assertThat(state()).isEqualTo("DEAD");
        assertThat(count("lx_notify_receipt")).isZero();
    }

    @Test
    void aWorkerWithoutTheConfiguredChannelDoesNotQuarantineAnotherWorkersJob() {
        publisher.enqueue(webhook());

        assertThat(worker(List.of()).dispatch(10)).isZero();
        assertThat(sql.queryForObject(
            "select attempts from lx_notify_outbox where delivery_id = ?", Integer.class, id
        )).isZero();

        var capable = worker(List.of(transport(() -> DeliveryResult.ACCEPTED)));
        assertThat(capable.dispatch(10)).isOne();
        assertThat(capable.dispatch(10)).isZero();
    }

    @Test
    void neverResendsAfterLosingTheLeaseToAnExternalChannel() {
        publisher.enqueue(webhook());
        sql.update("""
            update lx_notify_outbox set state = 'SENDING', lease_id = ?, available_at = now() - interval '1 minute'
            where delivery_id = ?
            """, UUID.randomUUID(), id);
        var sent = new AtomicInteger();
        var dispatcher = worker(List.of(transport(() -> {
            sent.incrementAndGet();
            return DeliveryResult.ACCEPTED;
        })));

        dispatcher.dispatch(2);

        assertThat(sent).hasValue(0);
        assertThat(state()).isEqualTo("DEAD");
        assertThat(count("lx_notify_receipt")).isZero();
    }

    private void consumeConcurrently(List<NotificationTransport> transports) throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> worker(transports).dispatch(1));
            var b = executor.submit(() -> worker(transports).dispatch(1));

            assertThat(a.get(10, TimeUnit.SECONDS) + b.get(10, TimeUnit.SECONDS)).isOne();
        }
    }

    private NotificationDispatcher worker(List<NotificationTransport> transports) {
        return new JdbcNotificationDispatcher(sql, transactions, transports, 3);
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
        return new Notice(id, 12, 18, Channel.WEBHOOK, null, "通知", "内容");
    }

    private String state() {
        return sql.queryForObject("select state from lx_notify_outbox where delivery_id = ?", String.class, id);
    }

    private int count(String table) {
        return sql.queryForObject("select count(*) from " + table + " where delivery_id = ?", Integer.class, id);
    }

    private void due() {
        sql.update("update lx_notify_outbox set available_at = now() - interval '1 second' where delivery_id = ?", id);
    }
}
