package com.lucidx.system.app;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.storage.LocalObjectStore;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.system.app.dto.FilePageQuery;
import com.lucidx.system.app.service.FileService;
import com.lucidx.system.app.service.PermissionQueryService;
import com.lucidx.system.app.vo.FilePreview;
import com.lucidx.system.app.vo.FileVO;
import com.lucidx.system.domain.model.entity.FileUpload;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@TestPropertySource(properties = "lucidx.storage.enabled=true")
@Import(FilePreviewIntegrationTest.Storage.class)
class FilePreviewIntegrationTest extends AbstractPersistenceIntegrationTest {

	private static final byte[] CONTENT = "租户文档".getBytes(StandardCharsets.UTF_8);

	@TempDir
	static Path bucket;

	private final FileService files;

	private final ObjectStore store;

	private final PermissionQueryService permissions;

	@Autowired
	FilePreviewIntegrationTest(JdbcTemplate jdbcTemplate, FileService files, ObjectStore store,
			PermissionQueryService permissions) {
		super(jdbcTemplate);
		this.files = files;
		this.store = store;
		this.permissions = permissions;
	}

	@Test
	void filtersDetailAndPreviewRemainTenantScoped() throws Exception {
		AtomicReference<FileVO> created = new AtomicReference<>();
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file");
				BusinessActor foreign = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			owner.execute(() -> {
				created.set(this.files.upload("alpha.txt", "text/plain", CONTENT.length,
						new ByteArrayInputStream(CONTENT)));
				this.files.upload("zulu.txt", "text/plain", CONTENT.length, new ByteArrayInputStream(CONTENT));
			});
			owner.execute(() -> {
				FilePageQuery query = new FilePageQuery();
				query.setKeyword("alp");
				query.setMediaType("text/plain");
				assertThat(this.files.page(query).records()).containsExactly(created.get());
				assertThat(this.files.detail(created.get().id())).isEqualTo(created.get());
				FilePreview preview = this.files.preview(created.get().id());
				assertThat(preview.metadata()).isEqualTo(created.get());
				assertThat(preview.content()).isEqualTo(CONTENT);
			});
			foreign.execute(() -> {
				assertThatThrownBy(() -> this.files.detail(created.get().id()))
					.isInstanceOf(ServiceException.class);
				assertThatThrownBy(() -> this.files.preview(created.get().id()))
					.isInstanceOf(ServiceException.class);
			});
		}
	}

	@Test
	void previewRejectsCorruptDigestOversizeAndUnsupportedMedia() throws Exception {
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			owner.execute(() -> {
				FileVO file = this.files.upload("sample.txt", "text/plain", CONTENT.length,
						new ByteArrayInputStream(CONTENT));
				this.jdbcTemplate.update("update lx_file_object set sha256 = ? where id = ?", "0".repeat(64),
						file.id());
				assertThatThrownBy(() -> this.files.preview(file.id())).isInstanceOf(ServiceException.class);

				this.jdbcTemplate.update("update lx_file_object set sha256 = ?, byte_size = ? where id = ?",
						FileUpload.sha256(CONTENT), FileUpload.MAX_BYTES + 1L, file.id());
				assertThatThrownBy(() -> this.files.preview(file.id())).isInstanceOf(ServiceException.class);

				this.jdbcTemplate.update("""
					update lx_file_object set byte_size = ?, media_type = 'text/html' where id = ?
					""", CONTENT.length, file.id());
				assertThatThrownBy(() -> this.files.preview(file.id())).isInstanceOf(ServiceException.class);

				this.jdbcTemplate.update("update lx_file_object set media_type = 'image/svg+xml' where id = ?",
						file.id());
				assertThatThrownBy(() -> this.files.preview(file.id())).isInstanceOf(ServiceException.class);
			});
		}
	}

	@Test
	void previewRejectsMalformedUtf8EvenWhenTheStoredDigestMatches() throws Exception {
		try (BusinessActor owner = new BusinessActor(this.jdbcTemplate, this.permissions, "system:file")) {
			AtomicReference<FileVO> created = new AtomicReference<>();
			owner.execute(() -> created.set(this.files.upload("sample.txt", "text/plain", CONTENT.length,
					new ByteArrayInputStream(CONTENT))));
			String key = this.jdbcTemplate.queryForObject("select object_key from lx_file_object where id = ?",
					String.class, created.get().id());
			byte[] malformed = new byte[]{(byte) 0xc3, 0x28};
			this.store.delete(new ObjectKey(key));
			this.store.put(new ObjectKey(key), "text/plain", malformed.length,
					new ByteArrayInputStream(malformed));
			this.jdbcTemplate.update("update lx_file_object set byte_size = ?, sha256 = ? where id = ?",
					malformed.length, FileUpload.sha256(malformed), created.get().id());

			owner.execute(() -> assertThatThrownBy(() -> this.files.preview(created.get().id()))
				.isInstanceOf(ServiceException.class));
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
