package com.lucidx.system.adapter.web;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import jakarta.validation.Valid;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.FilePageQuery;
import com.lucidx.system.app.service.FileService;
import com.lucidx.system.app.vo.FileDownload;
import com.lucidx.system.app.vo.FilePreview;
import com.lucidx.system.app.vo.FileVO;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/system/file")
@ConditionalOnProperty(name = "lucidx.storage.enabled", havingValue = "true")
public class FileController {
	private final FileService files;

	public FileController(FileService files) {
		this.files = files;
	}

	@GetMapping("/page")
	@PreAuthorize("hasAuthority('system:file:list')")
	public R<PageResult<FileVO>> page(@Valid FilePageQuery query) {
		return R.ok(this.files.page(query));
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAuthority('system:file:list')")
	public R<FileVO> detail(@PathVariable("id") long id) {
		return R.ok(this.files.detail(id));
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("hasAuthority('system:file:upload')")
	public R<FileVO> upload(@RequestParam("file") MultipartFile file) throws IOException {
		try (InputStream content = file.getInputStream()) {
			return R.ok(this.files.upload(file.getOriginalFilename(), file.getContentType(), file.getSize(), content));
		}
	}

	@GetMapping("/{id}/download")
	@PreAuthorize("hasAuthority('system:file:download')")
	public ResponseEntity<byte[]> download(@PathVariable("id") long id) {
		FileDownload file = this.files.download(id);
		ContentDisposition disposition = ContentDisposition.attachment()
			.filename(file.metadata().fileName(), StandardCharsets.UTF_8)
			.build();
		return ResponseEntity.ok()
			.cacheControl(CacheControl.noStore())
			.header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
			.header("X-Content-Type-Options", "nosniff")
			.contentLength(file.metadata().byteSize())
			.contentType(MediaType.APPLICATION_OCTET_STREAM)
			.body(file.content());
	}

	@GetMapping("/{id}/preview")
	@PreAuthorize("hasAuthority('system:file:download')")
	public ResponseEntity<byte[]> preview(@PathVariable("id") long id) {
		FilePreview file = this.files.preview(id);
		MediaType contentType = MediaType.parseMediaType(file.metadata().mediaType());
		if (MediaType.TEXT_PLAIN.equalsTypeAndSubtype(contentType)) {
			contentType = new MediaType(contentType, StandardCharsets.UTF_8);
		}
		ContentDisposition disposition = ContentDisposition.inline()
			.filename(file.metadata().fileName(), StandardCharsets.UTF_8)
			.build();
		return ResponseEntity.ok()
			.cacheControl(CacheControl.noStore())
			.header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
			.header("X-Content-Type-Options", "nosniff")
			.header("Content-Security-Policy",
				"default-src 'none'; style-src 'unsafe-inline'; img-src data:; sandbox")
			.contentLength(file.metadata().byteSize())
			.contentType(contentType)
			.body(file.content());
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:file:delete')")
	public R<Void> delete(@PathVariable("id") long id) {
		this.files.delete(id);
		return R.ok();
	}
}
