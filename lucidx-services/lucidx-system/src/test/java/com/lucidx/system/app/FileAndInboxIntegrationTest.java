package com.lucidx.system.app;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.notify.Notice;
import com.lucidx.common.notify.NoticePublisher;
import com.lucidx.common.notify.NotificationDispatcher;
import com.lucidx.common.storage.LocalObjectStore;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.system.app.service.FileService;
import com.lucidx.system.app.service.InboxService;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.vo.FileDownload;
import com.lucidx.system.app.vo.FileVO;
import com.lucidx.system.app.vo.InboxVO;
import com.lucidx.system.domain.gateway.FileCleanupGateway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;

@TestPropertySource(properties = {"lucidx.storage.enabled=true", "lucidx.notify.enabled=true"})
@Import(FileAndInboxIntegrationTest.Storage.class)
@MockitoSpyBean(types = ObjectStore.class)
class FileAndInboxIntegrationTest extends AbstractPersistenceIntegrationTest {
	private static final byte[] CONTENT = "租户文档".getBytes(StandardCharsets.UTF_8);

	@TempDir
	static Path bucket;

	private final FileService files;

	private final FileCleanupGateway cleanup;

	private final ObjectStore store;

	private final InboxService inbox;

	private final PermissionQueryService permissions;

	private final NoticePublisher publisher;

	private final NotificationDispatcher dispatcher;

	@Autowired
	FileAndInboxIntegrationTest(
		JdbcTemplate jdbcTemplate,
		FileService files,
		FileCleanupGateway cleanup,
		ObjectStore store,
		InboxService inbox,
		PermissionQueryService permissions,
		NoticePublisher publisher,
		NotificationDispatcher dispatcher
	) {
		super(jdbcTemplate);
		this.files = files;
		this.cleanup = cleanup;
		this.store = store;
		this.inbox = inbox;
		this.permissions = permissions;
		this.publisher = publisher;
		this.dispatcher = dispatcher;
	}

	@Test
	void roundTripEnforcesSecondAuthorizationAndMakesForeignAndAbsentObjectsIndistinguishable() throws Exception {
		AtomicLong fileId = new AtomicLong();
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file");
			BusinessActor foreign = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			owner.execute(() -> {
				FileVO created = this.files.upload("资料.txt", "text/plain", CONTENT.length,
						new ByteArrayInputStream(CONTENT));
				fileId.set(created.id());

				FileDownload stored = this.files.download(created.id());
				assertThat(stored.content()).isEqualTo(CONTENT);
				assertThat(created.sha256()).hasSize(64);
				assertThat(this.files.page(new PageQuery()).records()).containsExactly(created);
			});
			String key = this.jdbcTemplate.queryForObject("""
				select object_key from lx_file_object where tenant_id = ? and owner_user_id = ? and id = ?
				""", String.class, owner.tenant(), owner.user(), fileId.get());
			assertThat(key).startsWith(owner.tenant() + "/").doesNotContain("资料");
			assertThat(this.jdbcTemplate.queryForObject("select count(*) from lx_file_cleanup where object_key = ?",
					Long.class, key)).isZero();

			foreign.execute(() -> {
				ServiceException hidden = catchThrowableOfType(ServiceException.class,
						() -> this.files.download(fileId.get()));
				ServiceException absent = catchThrowableOfType(ServiceException.class, () -> this.files.download(1L));

				assertThat(hidden.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode());
				assertThat(hidden.getMessage()).isEqualTo(absent.getMessage());
				assertThatThrownBy(() -> this.files.delete(fileId.get())).isInstanceOf(ServiceException.class);
				assertThat(this.files.page(new PageQuery()).records()).isEmpty();
			});

			doThrow(new IOException("offline")).doCallRealMethod().when(this.store).delete(any());
			owner.execute(() -> this.files.delete(fileId.get()));
			assertThat(this.cleanup.clean(5)).isOne();
			assertThat(this.cleanup.clean(5)).isZero();
			assertThat(this.jdbcTemplate.queryForObject(
				"select attempts from lx_file_cleanup where object_key = ?", Integer.class, key
			)).isOne();
			this.jdbcTemplate.update("update lx_file_cleanup set available_at = now() where object_key = ?", key);

			assertThat(this.cleanup.clean(5)).isOne();
			assertThatThrownBy(() -> this.store.open(new ObjectKey(key))).isInstanceOf(IOException.class);
			assertThat(this.jdbcTemplate.queryForList("""
				select event_json->>'operation' from lx_sys_audit_outbox
				where tenant_id = ? and event_json->>'outcome' = 'SUCCESS'
				""", String.class, owner.tenant())).contains("system:file:upload", "system:file:download",
						"system:file:delete");
		}
		assertThatThrownBy(() -> this.files.download(fileId.get())).isInstanceOf(ServiceException.class);
	}

	@Test
	void interruptedStorageKeepsACleanupIntentAndNeverPublishesMetadata() throws Exception {
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			doThrow(new IOException("lost connection")).when(this.store).put(any(), anyString(), anyLong(), any());
			owner.execute(() -> assertThatThrownBy(
				() -> this.files.upload("sample.txt", "text/plain", CONTENT.length, new ByteArrayInputStream(CONTENT))
			).isInstanceOf(ServiceException.class));

			assertThat(this.jdbcTemplate.queryForObject(
				"select count(*) from lx_file_object where tenant_id = ?", Long.class, owner.tenant()
			)).isZero();
			assertThat(this.jdbcTemplate.update(
				"update lx_file_cleanup set available_at = now() where tenant_id = ?", owner.tenant()
			)).isOne();
			assertThat(this.cleanup.clean(1)).isOne();
		}
	}

	@Test
	void checksIntegrityBeforeReturningAnyUserContent() throws Exception {
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			owner.execute(() -> {
				FileVO item = this.files.upload("sample.txt", "text/plain", CONTENT.length,
						new ByteArrayInputStream(CONTENT));
				this.jdbcTemplate.update("update lx_file_object set sha256 = ? where id = ?", "0".repeat(64),
						item.id());

				assertThatThrownBy(() -> this.files.download(item.id())).isInstanceOf(ServiceException.class);

				this.files.delete(item.id());
			});
			this.cleanup.clean(10);
		}
	}

	@Test
	void showsOnlyRecipientMessagesEvenWhenTheRoleCanReadTheWholeTenant() throws Exception {
		UUID first = UUID.randomUUID();
		UUID second = UUID.randomUUID();
		try (BusinessActor actor = new BusinessActor(this.jdbcTemplate, this.permissions, "system:notification")) {
			this.jdbcTemplate.update("update lx_sys_role set data_scope = 'ALL' where tenant_id = ?", actor.tenant());
			actor.execute(() -> {
				this.publisher.enqueue(Notice.inbox(first, actor.tenant(), actor.user(), "标题", "正文"));
				this.publisher.enqueue(Notice.inbox(second, actor.tenant(), actor.user() + 1, "他人", "不可见"));
			});
			this.dispatcher.dispatch(10);

			actor.execute(() -> {
				PageResult<InboxVO> page = this.inbox.page(new PageQuery());
				assertThat(page.total()).isOne();
				InboxVO message = page.records().getFirst();
				assertThat(message.subject()).isEqualTo("标题");
				assertThat(message.readAt()).isNull();
				Long hidden = this.jdbcTemplate.queryForObject("select id from lx_notify_inbox where delivery_id = ?",
						Long.class, second);

				assertThatThrownBy(() -> this.inbox.markRead(hidden)).isInstanceOf(ServiceException.class);
				this.inbox.markRead(message.id());
				this.inbox.markRead(message.id());

				assertThat(this.inbox.page(new PageQuery()).records().getFirst().readAt()).isNotNull();
			});
		}
		finally {
			for (String table : java.util.List.of("lx_notify_outbox", "lx_notify_receipt", "lx_notify_inbox")) {
				this.jdbcTemplate.update("delete from " + table + " where delivery_id in (?, ?)", first, second);
			}
		}
	}

	@Test
	void fileAndInboxPagesHonorWhitelistedSorting() throws Exception {
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file");
			BusinessActor recipient = new BusinessActor(this.jdbcTemplate, this.permissions, "system:notification")) {
			owner.execute(() -> {
				this.files.upload("alpha.txt", "text/plain", CONTENT.length, new ByteArrayInputStream(CONTENT));
				this.files.upload("zulu.txt", "text/plain", CONTENT.length, new ByteArrayInputStream(CONTENT));
				PageQuery query = new PageQuery();
				query.setOrderBy("file_name");
				query.setOrderDirection("ASC");
				assertThat(this.files.page(query).records())
					.extracting(FileVO::fileName)
					.containsExactly("alpha.txt", "zulu.txt");
			});

			UUID zulu = UUID.randomUUID();
			UUID alpha = UUID.randomUUID();
			recipient.execute(() -> {
				this.publisher.enqueue(Notice.inbox(alpha, recipient.tenant(), recipient.user(), "Alpha", "正文"));
				this.publisher.enqueue(Notice.inbox(zulu, recipient.tenant(), recipient.user(), "Zulu", "正文"));
			});
			this.dispatcher.dispatch(10);
			recipient.execute(() -> {
				PageQuery query = new PageQuery();
				query.setOrderBy("subject");
				query.setOrderDirection("ASC");
				assertThat(this.inbox.page(query).records())
					.extracting(InboxVO::subject)
					.containsExactly("Alpha", "Zulu");
			});
			this.jdbcTemplate.update("delete from lx_notify_inbox where delivery_id in (?, ?)", zulu, alpha);
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class Storage {
		@Bean
		ObjectStore objects() throws IOException {
			return new LocalObjectStore(bucket);
		}
	}
}
