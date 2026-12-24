package com.lucidx.system.app;

import java.util.List;
import java.util.UUID;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.notify.Notice;
import com.lucidx.common.notify.NoticePublisher;
import com.lucidx.common.notify.NotificationDispatcher;
import com.lucidx.system.app.dto.InboxPageQuery;
import com.lucidx.system.app.dto.NotificationPreferenceCmd;
import com.lucidx.system.app.service.InboxService;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.vo.InboxSummaryVO;
import com.lucidx.system.app.vo.InboxVO;
import com.lucidx.system.app.vo.NotificationChannelStatusVO;
import com.lucidx.system.app.vo.NotificationPreferenceVO;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationCenterIntegrationTest extends AbstractPersistenceIntegrationTest {

	private final InboxService inbox;

	private final NoticePublisher publisher;

	private final NotificationDispatcher dispatcher;

	private final PermissionQueryService permissions;

	@Autowired
	NotificationCenterIntegrationTest(JdbcTemplate jdbcTemplate, InboxService inbox,
			NoticePublisher publisher, NotificationDispatcher dispatcher,
			PermissionQueryService permissions) {
		super(jdbcTemplate);
		this.inbox = inbox;
		this.publisher = publisher;
		this.dispatcher = dispatcher;
		this.permissions = permissions;
	}

	@Test
	void typedInboxSupportsFiltersUnreadBatchReadAndPreferences() throws Exception {
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:notification")) {
			UUID system = UUID.randomUUID();
			UUID security = UUID.randomUUID();
			UUID foreign = UUID.randomUUID();
			actor.execute(() -> {
				this.publisher.enqueue(Notice.inbox(system, actor.tenant(), actor.user(), "系统", "正文", "SYSTEM"));
				this.publisher.enqueue(Notice.inbox(security, actor.tenant(), actor.user(), "安全", "正文", "SECURITY"));
				this.publisher.enqueue(Notice.inbox(foreign, actor.tenant(), actor.user() + 1, "他人", "不可见", "SYSTEM"));
			});
			this.dispatcher.dispatch(10);

			actor.execute(() -> {
				InboxPageQuery securityFilter = new InboxPageQuery();
				securityFilter.setNotificationType("SECURITY");
				PageResult<InboxVO> filtered = this.inbox.page(securityFilter);
				assertThat(filtered.records()).singleElement().satisfies(row -> {
					assertThat(row.subject()).isEqualTo("安全");
					assertThat(row.notificationType()).isEqualTo("SECURITY");
				});

				InboxSummaryVO summary = this.inbox.summary();
				assertThat(summary.unreadCount()).isEqualTo(2);
				assertThat(summary.availableTypes()).contains("SYSTEM", "SECURITY").doesNotContain("OTHER");
				assertThat(summary.channelStatuses()).isNotEmpty();

				this.inbox.markReadAll();
				assertThat(this.inbox.summary().unreadCount()).isZero();

				this.inbox.savePreferences(List.of(
					new NotificationPreferenceCmd("IN_APP", "SECURITY", false),
					new NotificationPreferenceCmd("SMTP", "SECURITY", true)
				));
				List<NotificationPreferenceVO> preferences = this.inbox.preferences();
				assertThat(preferences).hasSize(2).anySatisfy(preference -> {
					assertThat(preference.channel()).isEqualTo("IN_APP");
					assertThat(preference.notificationType()).isEqualTo("SECURITY");
					assertThat(preference.enabled()).isFalse();
				});
			});

			assertThat(this.jdbcTemplate.queryForObject(
				"select count(*) from lx_notify_inbox where owner_user_id = ? and read_at is null",
				Long.class, actor.user() + 1)).isOne();
		}
		finally {
			this.jdbcTemplate.update("delete from lx_notify_preference where tenant_id in "
				+ "(select id from lx_sys_tenant where tenant_code like 'it-%')");
		}
	}

	@Test
	void markReadAllShouldUpdateAtMostOneBoundedBatch() throws Exception {
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:notification")) {
			this.jdbcTemplate.update("""
				insert into lx_notify_inbox
					(id, tenant_id, owner_user_id, delivery_id, subject, body, created_by, updated_by)
				select ? + g.n, ?, ?, gen_random_uuid(), '批量', '正文', 'test', 'test'
				from generate_series(1, 1001) g(n)
				""", IdGenerator.nextId(), actor.tenant(), actor.user());
			int[] updated = new int[1];
			actor.execute(() -> updated[0] = this.inbox.markReadAll());

			assertThat(updated[0]).isEqualTo(1000);
			assertThat(this.jdbcTemplate.queryForObject(
				"select count(*) from lx_notify_inbox where tenant_id = ? and owner_user_id = ? and read_at is null",
				Long.class, actor.tenant(), actor.user())).isOne();
		}
		finally {
			this.jdbcTemplate.update("delete from lx_notify_inbox where tenant_id in "
				+ "(select id from lx_sys_tenant where tenant_code like 'it-%')");
		}
	}

	@Test
	void channelStatusesAreScopedToTheCurrentRecipient() throws Exception {
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:notification")) {
			UUID smtp = UUID.randomUUID();
			UUID webhook = UUID.randomUUID();
			UUID foreign = UUID.randomUUID();
			this.jdbcTemplate.update("""
				insert into lx_notify_outbox
					(tenant_id, owner_user_id, recipient_id, delivery_id, channel, address, subject, body, state,
					created_by, updated_by)
				values (?, ?, ?, ?, 'SMTP', 'recipient@example.invalid', '邮件', '正文', 'DELIVERED', 'test', 'test')
				""", actor.tenant(), actor.user(), actor.user(), smtp);
			this.jdbcTemplate.update("""
				insert into lx_notify_receipt
					(tenant_id, owner_user_id, delivery_id, channel, created_by, updated_by)
				values (?, ?, ?, 'SMTP', 'test', 'test')
				""", actor.tenant(), actor.user(), smtp);
			this.jdbcTemplate.update("""
				insert into lx_notify_outbox
					(tenant_id, owner_user_id, recipient_id, delivery_id, channel, subject, body, state,
					created_by, updated_by)
				values (?, ?, ?, ?, 'WEBHOOK', 'Webhook', '正文', 'DEAD', 'test', 'test')
				""", actor.tenant(), actor.user(), actor.user(), webhook);
			this.jdbcTemplate.update("""
				insert into lx_notify_outbox
					(tenant_id, owner_user_id, recipient_id, delivery_id, channel, address, subject, body, state,
					created_by, updated_by)
				values (?, ?, ?, ?, 'SMTP', 'other@example.invalid', '他人', '不可见', 'DEAD', 'test', 'test')
				""", actor.tenant(), actor.user() + 1, actor.user() + 1, foreign);

			actor.execute(() -> {
				InboxSummaryVO summary = this.inbox.summary();
				List<NotificationChannelStatusVO> smtpStatus = summary.channelStatuses().stream()
					.filter(status -> status.channel().equals("SMTP"))
					.toList();
				assertThat(smtpStatus).singleElement().satisfies(status -> {
					assertThat(status.delivered()).isOne();
					assertThat(status.dead()).isZero();
				});
				assertThat(summary.channelStatuses()).anySatisfy(status -> {
					assertThat(status.channel()).isEqualTo("WEBHOOK");
					assertThat(status.dead()).isOne();
				});
			});
		}
		finally {
			this.jdbcTemplate.update("delete from lx_notify_receipt where tenant_id in "
				+ "(select id from lx_sys_tenant where tenant_code like 'it-%')");
			this.jdbcTemplate.update("delete from lx_notify_outbox where tenant_id in "
				+ "(select id from lx_sys_tenant where tenant_code like 'it-%')");
		}
	}

	@Test
	void invalidPreferencesAreRejected() throws Exception {
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:notification")) {
			actor.execute(() -> {
				assertThatThrownBy(() -> this.inbox.savePreferences(List.of(
					new NotificationPreferenceCmd("UNKNOWN", "SYSTEM", true))))
					.isInstanceOf(ServiceException.class);
				assertThatThrownBy(() -> this.inbox.savePreferences(List.of(
					new NotificationPreferenceCmd("IN_APP", "bad type", true))))
					.isInstanceOf(ServiceException.class);
			});
		}
	}

	@Test
	void disabledPreferenceSuppressesOnlyMatchingFutureDeliveries() throws Exception {
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:notification")) {
			actor.execute(() -> this.inbox.savePreferences(List.of(
				new NotificationPreferenceCmd("IN_APP", "SECURITY", false))));
			UUID blocked = UUID.randomUUID();
			UUID allowed = UUID.randomUUID();
			actor.execute(() -> {
				this.publisher.enqueue(Notice.inbox(blocked, actor.tenant(), actor.user(), "安全", "正文", "SECURITY"));
				this.publisher.enqueue(Notice.inbox(allowed, actor.tenant(), actor.user(), "系统", "正文", "SYSTEM"));
			});
			this.dispatcher.dispatch(10);

			assertThat(this.jdbcTemplate.queryForObject(
				"select count(*) from lx_notify_outbox where tenant_id = ? and delivery_id = ?",
				Long.class, actor.tenant(), blocked)).isZero();
			assertThat(this.jdbcTemplate.queryForObject(
				"select count(*) from lx_notify_inbox where tenant_id = ? and delivery_id = ?",
				Long.class, actor.tenant(), allowed)).isOne();
		}
		finally {
			this.jdbcTemplate.update("delete from lx_notify_receipt where tenant_id in "
				+ "(select id from lx_sys_tenant where tenant_code like 'it-%')");
			this.jdbcTemplate.update("delete from lx_notify_inbox where tenant_id in "
				+ "(select id from lx_sys_tenant where tenant_code like 'it-%')");
			this.jdbcTemplate.update("delete from lx_notify_outbox where tenant_id in "
				+ "(select id from lx_sys_tenant where tenant_code like 'it-%')");
			this.jdbcTemplate.update("delete from lx_notify_preference where tenant_id in "
				+ "(select id from lx_sys_tenant where tenant_code like 'it-%')");
		}
	}
}
