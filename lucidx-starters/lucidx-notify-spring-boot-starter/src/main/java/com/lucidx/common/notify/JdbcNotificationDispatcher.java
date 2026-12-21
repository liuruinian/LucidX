package com.lucidx.common.notify;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.lucidx.common.core.util.IdGenerator;

/**
 * 后台任务跨租户领取到期记录。后续操作均携带该记录的租户、投递 ID 和领取凭证。
 * 外部调用在事务之外执行，丢失确认时进入死信，不自动重发。
 */
public final class JdbcNotificationDispatcher implements NotificationDispatcher {
    private static final Logger log = LoggerFactory.getLogger(JdbcNotificationDispatcher.class);

    private final JdbcTemplate sql;

    private final TransactionTemplate isolated;

    private final Map<Channel, NotificationTransport> transports = new EnumMap<>(Channel.class);

    private final NamedParameterJdbcTemplate claims;

    private final List<String> channels;

    private final int maxAttempts;

    public JdbcNotificationDispatcher(
        JdbcTemplate sql,
        PlatformTransactionManager transactions,
        List<NotificationTransport> senders,
        int maxAttempts
    ) {
        this.sql = sql;
        this.claims = new NamedParameterJdbcTemplate(sql);
        this.isolated = new TransactionTemplate(transactions);
        this.isolated.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        if (maxAttempts < 1 || maxAttempts > 10) {
            throw new IllegalArgumentException("通知投递上限必须在 1 到 10 次之间");
        }
        this.maxAttempts = maxAttempts;

        for (var sender : senders) {
            if (sender.channel() == Channel.IN_APP || transports.putIfAbsent(sender.channel(), sender) != null) {
                throw new IllegalArgumentException("通知渠道重复或占用了站内信");
            }
        }

        // 滚动启用扩展时，不支持该渠道的副本不能抢走任务并误判为永久拒绝。
        var enabled = java.util.EnumSet.of(Channel.IN_APP);
        enabled.addAll(transports.keySet());
        this.channels = enabled.stream()
            .map(Channel::name)
            .toList();
    }

    @Override
    public int dispatch(int limit) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("通知批量上限必须在 1 到 100 之间");
        }

        int processed = 0;
        while (processed < limit) {
            var claim = isolated.execute(status -> claim());
            if (claim == null) {
                break;
            }
            process(claim);
            processed++;
        }
        return processed;
    }

    private Claim claim() {
        var jobs = claims.query("""
            select * from lx_notify_outbox
            where channel in (:channels) and state in ('READY', 'SENDING') and available_at <= clock_timestamp()
            order by available_at, tenant_id, delivery_id
            limit 1 for update skip locked
            """, Map.of("channels", channels), (row, index) -> new Claim(
            JdbcNoticePublisher.read(row),
            row.getInt("attempts") + 1,
            UUID.randomUUID(),
            "SENDING".equals(row.getString("state"))
        ));
        if (jobs.isEmpty()) {
            return null;
        }
        var claim = jobs.getFirst();
        var notice = claim.notice();
        expectOne(sql.update("""
            update lx_notify_outbox set state = 'SENDING', attempts = ?, lease_id = ?,
              available_at = clock_timestamp() + interval '5 minutes', updated_at = now()
            where tenant_id = ? and delivery_id = ?
            """, claim.attempt(), claim.lease(), notice.tenantId(), notice.deliveryId()));
        return claim;
    }

    private void process(Claim claim) {
        if (claim.notice().channel() == Channel.IN_APP) {
            try {
                isolated.executeWithoutResult(status -> complete(claim, true));
            } catch (RuntimeException error) {
                logFailure(claim, error);
                fail(claim, DeliveryResult.RETRYABLE);
            }
            return;
        }

        if (claim.expired()) {
            fail(claim, DeliveryResult.UNKNOWN);
            return;
        }
        DeliveryResult result = deliver(claim);
        if (result == DeliveryResult.ACCEPTED) {
            isolated.executeWithoutResult(status -> complete(claim, false));
        } else {
            fail(claim, result);
        }
    }

    private DeliveryResult deliver(Claim claim) {
        var transport = transports.get(claim.notice().channel());
        if (transport == null) {
            return DeliveryResult.REJECTED;
        }
        try {
            return java.util.Objects.requireNonNull(transport.deliver(claim.notice()));
        } catch (RuntimeException error) {
            logFailure(claim, error);
            return DeliveryResult.UNKNOWN;
        }
    }

    private void complete(Claim claim, boolean inbox) {
        var notice = claim.notice();
        expectOne(sql.update("""
            update lx_notify_outbox set state = 'DELIVERED', lease_id = null, failure_code = null, updated_at = now()
            where tenant_id = ? and delivery_id = ? and state = 'SENDING' and lease_id = ?
            """, notice.tenantId(), notice.deliveryId(), claim.lease()));

        if (inbox) {
            expectOne(sql.update("""
                insert into lx_notify_inbox (id, tenant_id, delivery_id, owner_user_id, subject, body, created_by, updated_by)
                values (?, ?, ?, ?, ?, ?, 'notifier', 'notifier')
                """, IdGenerator.nextId(), notice.tenantId(), notice.deliveryId(), notice.recipientId(), notice.subject(), notice.body()));
        }
        expectOne(sql.update("""
            insert into lx_notify_receipt (tenant_id, delivery_id, owner_user_id, channel, created_by, updated_by)
            values (?, ?, ?, ?, 'notifier', 'notifier')
            """, notice.tenantId(), notice.deliveryId(), notice.recipientId(), notice.channel().name()));
    }

    private void fail(Claim claim, DeliveryResult result) {
        var notice = claim.notice();
        boolean retry = result == DeliveryResult.RETRYABLE && claim.attempt() < maxAttempts;
        int delaySeconds = retry ? 5 << (claim.attempt() - 1) : 0;
        String state = retry ? "READY" : "DEAD";
        isolated.executeWithoutResult(status -> expectOne(sql.update("""
            update lx_notify_outbox set state = ?, lease_id = null, failure_code = ?, updated_at = now(),
              available_at = clock_timestamp() + make_interval(secs => ?)
            where tenant_id = ? and delivery_id = ? and state = 'SENDING' and lease_id = ?
            """, state, result.name(), delaySeconds, notice.tenantId(), notice.deliveryId(), claim.lease())));

        if (!retry) {
            log.error("NOTIFY_DEAD deliveryId={} channel={} reason={}", notice.deliveryId(), notice.channel(), result);
        }
    }

    private static void logFailure(Claim claim, RuntimeException error) {
        log.warn("NOTIFY_DELIVERY_FAILURE deliveryId={} errorType={}", claim.notice().deliveryId(), error.getClass().getSimpleName());
    }

    private static void expectOne(int affected) {
        if (affected != 1) {
            throw new IllegalStateException("通知领取凭证已失效或投递记录未持久化");
        }
    }

    private record Claim(
        Notice notice,
        int attempt,
        UUID lease,
        boolean expired
    ) {
    }
}
