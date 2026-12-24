package com.lucidx.system.app;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.storage.LocalObjectStore;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.system.app.service.FileService;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.domain.gateway.AuditGateway;
import com.lucidx.system.domain.gateway.FileCleanupGateway;
import com.lucidx.system.domain.gateway.FileGateway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

@TestPropertySource(properties = "lucidx.storage.enabled=true")
@Import(FileTransactionBoundaryIntegrationTest.Storage.class)
@MockitoSpyBean(types = {ObjectStore.class, FileGateway.class, AuditGateway.class})
class FileTransactionBoundaryIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final byte[] CONTENT = "transaction-boundary".getBytes(StandardCharsets.UTF_8);

	@TempDir
	static Path bucket;

	private final FileService files;

	private final FileGateway fileGateway;

	private final ObjectStore store;

	private final AuditGateway auditGateway;

	private final FileCleanupGateway cleanup;

	private final PermissionQueryService permissions;

	private final PlatformTransactionManager transactions;

	@Autowired
	FileTransactionBoundaryIntegrationTest(
			JdbcTemplate jdbcTemplate,
			FileService files,
			FileGateway fileGateway,
			ObjectStore store,
			AuditGateway auditGateway,
			FileCleanupGateway cleanup,
			PermissionQueryService permissions,
			PlatformTransactionManager transactions
	) {
		super(jdbcTemplate);
		this.files = files;
		this.fileGateway = fileGateway;
		this.store = store;
		this.auditGateway = auditGateway;
		this.cleanup = cleanup;
		this.permissions = permissions;
		this.transactions = transactions;
	}

	@Test
	void objectStorageIoRunsOutsideDatabaseTransactions() throws Exception {
		AtomicBoolean putInsideTransaction = new AtomicBoolean(true);
		AtomicBoolean openInsideTransaction = new AtomicBoolean(true);
		AtomicBoolean deleteInsideTransaction = new AtomicBoolean(true);
		doAnswer(invocation -> {
			putInsideTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
			return invocation.callRealMethod();
		}).when(this.store).put(any(), any(), anyLong(), any());
		doAnswer(invocation -> {
			openInsideTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
			return invocation.callRealMethod();
		}).when(this.store).open(any());
		doAnswer(invocation -> {
			deleteInsideTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
			return invocation.callRealMethod();
		}).when(this.store).delete(any());

		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			owner.execute(() -> {
				var created = this.files.upload("boundary.txt", "text/plain", CONTENT.length,
						new ByteArrayInputStream(CONTENT));
				this.files.download(created.id());
				this.files.preview(created.id());
				this.files.delete(created.id());
			});
			this.cleanup.clean(10);
		}

		assertThat(putInsideTransaction).isFalse();
		assertThat(openInsideTransaction).isFalse();
		assertThat(deleteInsideTransaction).isFalse();
	}

	@Test
	void ambientTransactionDoesNotWrapObjectStorageIo() throws Exception {
		AtomicBoolean putInsideTransaction = new AtomicBoolean(true);
		AtomicBoolean openInsideTransaction = new AtomicBoolean(true);
		doAnswer(invocation -> {
			putInsideTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
			return invocation.callRealMethod();
		}).when(this.store).put(any(), any(), anyLong(), any());
		doAnswer(invocation -> {
			openInsideTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
			return invocation.callRealMethod();
		}).when(this.store).open(any());

		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			owner.execute(() -> new TransactionTemplate(this.transactions).executeWithoutResult(status -> {
				var created = this.files.upload("ambient.txt", "text/plain", CONTENT.length,
						new ByteArrayInputStream(CONTENT));
				this.files.download(created.id());
				this.files.preview(created.id());
				this.files.delete(created.id());
			}));
			this.cleanup.clean(10);
		}

		assertThat(putInsideTransaction).isFalse();
		assertThat(openInsideTransaction).isFalse();
	}

	@Test
	void storageWriteFailureIsAudited() throws Exception {
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			doThrow(new IOException("offline")).when(this.store).put(any(), any(), anyLong(), any());

			owner.execute(() -> assertThatThrownBy(() -> this.files.upload("failed.txt", "text/plain",
					CONTENT.length, new ByteArrayInputStream(CONTENT))).isInstanceOf(ServiceException.class));

			assertThat(this.jdbcTemplate.queryForObject("""
					select count(*) from lx_sys_audit_outbox
					where tenant_id = ? and event_json->>'operation' = 'system:file:upload'
					and event_json->>'outcome' = 'FAILURE'
					""", Long.class, owner.tenant())).isOne();
		}
	}

	@Test
	void integrityFailureIsAudited() throws Exception {
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			owner.execute(() -> {
				var created = this.files.upload("integrity.txt", "text/plain", CONTENT.length,
						new ByteArrayInputStream(CONTENT));
				this.jdbcTemplate.update("update lx_file_object set sha256 = ? where id = ?", "0".repeat(64),
						created.id());

				assertThatThrownBy(() -> this.files.download(created.id())).isInstanceOf(ServiceException.class);
			});

			assertThat(this.jdbcTemplate.queryForObject("""
					select count(*) from lx_sys_audit_outbox
					where tenant_id = ? and event_json->>'operation' = 'system:file:download'
					and event_json->>'outcome' = 'FAILURE'
					""", Long.class, owner.tenant())).isOne();
		}
	}

	@Test
	void delayedUploadCannotOrphanAnObject() throws Exception {
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			doAnswer(invocation -> {
				this.jdbcTemplate.update("""
					update lx_file_cleanup set available_at = now(), lease_until = now() - interval '1 second'
					where tenant_id = ?
					""", owner.tenant());
				this.cleanup.clean(1);
				return invocation.callRealMethod();
			}).when(this.store).put(any(), any(), anyLong(), any());

			owner.execute(() -> assertThatThrownBy(() -> this.files.upload("delayed.txt", "text/plain",
					CONTENT.length, new ByteArrayInputStream(CONTENT))).isInstanceOf(RuntimeException.class));

			assertThat(this.jdbcTemplate.queryForObject(
					"select count(*) from lx_file_object where tenant_id = ?", Long.class, owner.tenant())).isZero();
			assertThat(this.jdbcTemplate.queryForObject(
					"select count(*) from lx_file_cleanup where tenant_id = ?", Long.class, owner.tenant())).isOne();
			this.jdbcTemplate.update("update lx_file_cleanup set available_at = now() where tenant_id = ?",
					owner.tenant());
			assertThat(this.cleanup.clean(1)).isOne();
		}
	}

	@Test
	void metadataFailureKeepsCleanupIntentAndPublishesNoMetadata() throws Exception {
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			doThrow(new ServiceException(com.lucidx.common.core.ErrorCode.SYSTEM_ERROR, "metadata failed"))
					.when(this.fileGateway).insert(any(), anyLong());

			owner.execute(() -> assertThatThrownBy(() -> this.files.upload("metadata.txt", "text/plain",
					CONTENT.length, new ByteArrayInputStream(CONTENT))).isInstanceOf(ServiceException.class));

			assertThat(this.jdbcTemplate.queryForObject(
					"select count(*) from lx_file_object where tenant_id=?", Long.class, owner.tenant())).isZero();
			assertThat(this.jdbcTemplate.queryForObject(
					"select count(*) from lx_file_cleanup where tenant_id=?", Long.class, owner.tenant())).isOne();
		}
	}

	@Test
	void auditFailureRollsBackMetadataAndKeepsCleanupIntent() throws Exception {
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			doThrow(new IllegalStateException("audit failed")).when(this.auditGateway)
				.appendOutbox(any(AuditEvent.class));

			owner.execute(() -> assertThatThrownBy(() -> this.files.upload("audit.txt", "text/plain",
					CONTENT.length, new ByteArrayInputStream(CONTENT))).isInstanceOf(RuntimeException.class));

			assertThat(this.jdbcTemplate.queryForObject(
					"select count(*) from lx_file_object where tenant_id=?", Long.class, owner.tenant())).isZero();
			assertThat(this.jdbcTemplate.queryForObject(
					"select count(*) from lx_file_cleanup where tenant_id=?", Long.class, owner.tenant())).isOne();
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
