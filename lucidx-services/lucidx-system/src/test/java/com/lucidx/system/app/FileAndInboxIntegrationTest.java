package com.lucidx.system.app;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.notify.Notice;
import com.lucidx.common.notify.NoticePublisher;
import com.lucidx.common.notify.NotificationDispatcher;
import com.lucidx.common.storage.LocalObjectStore;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.system.app.service.FileService;
import com.lucidx.system.app.service.InboxService;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.domain.gateway.FileCleanupGateway;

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
        FileService files,
        FileCleanupGateway cleanup,
        ObjectStore store,
        InboxService inbox,
        PermissionQueryService permissions,
        NoticePublisher publisher,
        NotificationDispatcher dispatcher
    ) {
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
        var fileId = new AtomicLong();
        try (var owner = new BusinessActor(jdbcTemplate, permissions, "system:file");
             var foreign = new BusinessActor(jdbcTemplate, permissions, "system:file")) {
            owner.execute(() -> {
                var created = files.upload("资料.txt", "text/plain", CONTENT.length, new ByteArrayInputStream(CONTENT));
                fileId.set(created.id());

                var stored = files.download(created.id());
                assertThat(stored.content()).isEqualTo(CONTENT);
                assertThat(created.sha256()).hasSize(64);
                assertThat(files.page(new PageQuery()).records()).containsExactly(created);
            });
            String key = jdbcTemplate.queryForObject("""
                select object_key from lx_file_object where tenant_id = ? and owner_user_id = ? and id = ?
                """, String.class, owner.tenant(), owner.user(), fileId.get());
            assertThat(key).startsWith(owner.tenant() + "/").doesNotContain("资料");
            assertThat(jdbcTemplate.queryForObject("select count(*) from lx_file_cleanup where object_key = ?", Long.class, key)).isZero();

            foreign.execute(() -> {
                var hidden = catchThrowableOfType(ServiceException.class, () -> files.download(fileId.get()));
                var absent = catchThrowableOfType(ServiceException.class, () -> files.download(1L));

                assertThat(hidden.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode());
                assertThat(hidden.getMessage()).isEqualTo(absent.getMessage());
                assertThatThrownBy(() -> files.delete(fileId.get())).isInstanceOf(ServiceException.class);
                assertThat(files.page(new PageQuery()).records()).isEmpty();
            });

            doThrow(new IOException("offline")).doCallRealMethod().when(store).delete(any());
            owner.execute(() -> files.delete(fileId.get()));
            assertThat(cleanup.clean(5)).isOne();
            assertThat(cleanup.clean(5)).isZero();
            assertThat(jdbcTemplate.queryForObject(
                "select attempts from lx_file_cleanup where object_key = ?", Integer.class, key
            )).isOne();
            jdbcTemplate.update("update lx_file_cleanup set available_at = now() where object_key = ?", key);

            assertThat(cleanup.clean(5)).isOne();
            assertThatThrownBy(() -> store.open(new ObjectKey(key))).isInstanceOf(IOException.class);
            assertThat(jdbcTemplate.queryForList("""
                select event_json->>'operation' from lx_sys_audit_outbox
                where tenant_id = ? and event_json->>'outcome' = 'SUCCESS'
                """, String.class, owner.tenant())).contains("system:file:upload", "system:file:download", "system:file:delete");
        }
        assertThatThrownBy(() -> files.download(fileId.get())).isInstanceOf(ServiceException.class);
    }

    @Test
    void interruptedStorageKeepsACleanupIntentAndNeverPublishesMetadata() throws Exception {
        try (var owner = new BusinessActor(jdbcTemplate, permissions, "system:file")) {
            doThrow(new IOException("lost connection")).when(store).put(any(), anyString(), anyLong(), any());
            owner.execute(() -> assertThatThrownBy(
                () -> files.upload("sample.txt", "text/plain", CONTENT.length, new ByteArrayInputStream(CONTENT))
            ).isInstanceOf(ServiceException.class));

            assertThat(jdbcTemplate.queryForObject(
                "select count(*) from lx_file_object where tenant_id = ?", Long.class, owner.tenant()
            )).isZero();
            assertThat(jdbcTemplate.update(
                "update lx_file_cleanup set available_at = now() where tenant_id = ?", owner.tenant()
            )).isOne();
            assertThat(cleanup.clean(1)).isOne();
        }
    }

    @Test
    void checksIntegrityBeforeReturningAnyUserContent() throws Exception {
        try (var owner = new BusinessActor(jdbcTemplate, permissions, "system:file")) {
            owner.execute(() -> {
                var item = files.upload("sample.txt", "text/plain", CONTENT.length, new ByteArrayInputStream(CONTENT));
                jdbcTemplate.update("update lx_file_object set sha256 = ? where id = ?", "0".repeat(64), item.id());

                assertThatThrownBy(() -> files.download(item.id())).isInstanceOf(ServiceException.class);

                files.delete(item.id());
            });
            cleanup.clean(10);
        }
    }

    @Test
    void showsOnlyRecipientMessagesEvenWhenTheRoleCanReadTheWholeTenant() throws Exception {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        try (var actor = new BusinessActor(jdbcTemplate, permissions, "system:notification")) {
            jdbcTemplate.update("update lx_sys_role set data_scope = 'ALL' where tenant_id = ?", actor.tenant());
            actor.execute(() -> {
                publisher.enqueue(Notice.inbox(first, actor.tenant(), actor.user(), "标题", "正文"));
                publisher.enqueue(Notice.inbox(second, actor.tenant(), actor.user() + 1, "他人", "不可见"));
            });
            dispatcher.dispatch(10);

            actor.execute(() -> {
                var page = inbox.page(new PageQuery());
                assertThat(page.total()).isOne();
                var message = page.records().getFirst();
                assertThat(message.subject()).isEqualTo("标题");
                assertThat(message.readAt()).isNull();
                var hidden = jdbcTemplate.queryForObject("select id from lx_notify_inbox where delivery_id = ?", Long.class, second);

                assertThatThrownBy(() -> inbox.markRead(hidden)).isInstanceOf(ServiceException.class);
                inbox.markRead(message.id());
                inbox.markRead(message.id());

                assertThat(inbox.page(new PageQuery()).records().getFirst().readAt()).isNotNull();
            });
        } finally {
            for (String table : java.util.List.of("lx_notify_outbox", "lx_notify_receipt", "lx_notify_inbox")) {
                jdbcTemplate.update("delete from " + table + " where delivery_id in (?, ?)", first, second);
            }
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
