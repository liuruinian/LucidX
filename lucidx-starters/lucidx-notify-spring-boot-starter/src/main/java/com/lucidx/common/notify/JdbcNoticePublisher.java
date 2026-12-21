package com.lucidx.common.notify;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.TenantContextHolder;

/**
 * 生产方只写当前租户。收件人作为通知归属人，重复请求不能替换原收件人或内容。
 */
public final class JdbcNoticePublisher implements NoticePublisher {
    private final JdbcTemplate sql;

    private final TransactionTemplate required;

    public JdbcNoticePublisher(JdbcTemplate sql, PlatformTransactionManager transactions) {
        this.sql = sql;
        this.required = new TransactionTemplate(transactions);
    }

    @Override
    public void enqueue(Notice notice) {
        var tenant = TenantContextHolder.require();
        if (!tenant.allowsWrite() || tenant.isolation() != IsolationMode.ROW || tenant.tenantId() != notice.tenantId()) {
            throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED);
        }

        required.executeWithoutResult(status -> insert(notice));
    }

    private void insert(Notice notice) {
        int created = sql.update("""
            insert into lx_notify_outbox (
              tenant_id, delivery_id, owner_user_id, recipient_id, channel, address, subject, body, created_by, updated_by
            ) values (?, ?, ?, ?, ?, ?, ?, ?, 'notifier', 'notifier')
            on conflict (tenant_id, delivery_id) do nothing
            """,
            notice.tenantId(), notice.deliveryId(), notice.recipientId(), notice.recipientId(),
            notice.channel().name(), notice.address(), notice.subject(), notice.body()
        );
        if (created == 1) {
            return;
        }
        var existing = sql.queryForObject("""
            select * from lx_notify_outbox where tenant_id = ? and delivery_id = ?
            """, (row, index) -> read(row), notice.tenantId(), notice.deliveryId());
        if (!notice.equals(existing)) {
            throw new ServiceException(ErrorCode.CONFLICT, "通知投递编号已经关联其他内容");
        }
    }

    static Notice read(ResultSet row) throws SQLException {
        return new Notice(
            row.getObject("delivery_id", UUID.class),
            row.getLong("tenant_id"),
            row.getLong("recipient_id"),
            Channel.valueOf(row.getString("channel")),
            row.getString("address"),
            row.getString("subject"),
            row.getString("body")
        );
    }
}
