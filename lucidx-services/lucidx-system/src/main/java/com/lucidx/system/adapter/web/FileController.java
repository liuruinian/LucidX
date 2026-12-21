package com.lucidx.system.adapter.web;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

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

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.service.FileService;
import com.lucidx.system.app.vo.FileVO;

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
    public R<PageResult<FileVO>> page(PageQuery query) {
        return R.ok(files.page(query));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('system:file:upload')")
    public R<FileVO> upload(@RequestParam("file") MultipartFile file) throws IOException {
        try (var content = file.getInputStream()) {
            return R.ok(files.upload(file.getOriginalFilename(), file.getContentType(), file.getSize(), content));
        }
    }

    @GetMapping("/{id}/download")
    @PreAuthorize("hasAuthority('system:file:download')")
    public ResponseEntity<byte[]> download(@PathVariable("id") long id) {
        var file = files.download(id);
        var disposition = ContentDisposition.attachment()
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

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:file:delete')")
    public R<Void> delete(@PathVariable("id") long id) {
        files.delete(id);
        return R.ok();
    }
}
