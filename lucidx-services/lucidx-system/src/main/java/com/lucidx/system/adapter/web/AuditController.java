package com.lucidx.system.adapter.web;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.AuditPageQuery;
import com.lucidx.system.app.service.AuditService;
import com.lucidx.system.app.vo.AuditVO;
import com.lucidx.system.app.vo.AuditWindowVO;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/audit")
public class AuditController {
    private final AuditService service;

    public AuditController(AuditService service) {
        this.service = service;
    }

    @GetMapping(value = "/page", params = "!mode")
    @PreAuthorize("hasAuthority('system:audit:list')")
    public R<PageResult<AuditVO>> page(@Valid AuditPageQuery query) {
        return R.ok(service.page(query));
    }

    @GetMapping(value = "/page", params = "mode=cursor")
    @PreAuthorize("hasAuthority('system:audit:list')")
    public R<AuditWindowVO> window(@Valid AuditPageQuery query) {
        return R.ok(service.window(query));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('system:audit:list')")
    public R<AuditVO> detail(@PathVariable("id") String id) {
        return R.ok(service.detail(id));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('system:audit:export')")
    public ResponseEntity<byte[]> export(@Valid AuditPageQuery query) {
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
            .header("Content-Disposition", "attachment; filename=audit.csv")
            .contentType(new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
            .body(service.export(query));
    }
}
