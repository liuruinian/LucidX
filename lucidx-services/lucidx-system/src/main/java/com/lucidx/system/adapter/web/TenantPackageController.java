package com.lucidx.system.adapter.web;

import com.lucidx.common.core.R;
import com.lucidx.system.app.dto.TenantPackageBindCmd;
import com.lucidx.system.app.service.TenantPackageService;
import com.lucidx.system.app.vo.TenantPackageConfigVO;
import com.lucidx.system.app.vo.TenantPackagePreviewVO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 租户产品包配置接口（挂在租户下）。
 */
@RestController
@RequestMapping("/system/tenant/{tenantId}/package")
@Validated
public class TenantPackageController {

    private final TenantPackageService tenantPackageService;

    public TenantPackageController(TenantPackageService tenantPackageService) {
        this.tenantPackageService = tenantPackageService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('system:tenant:list')")
    public R<TenantPackageConfigVO> config(@PathVariable("tenantId") long tenantId) {
        return R.ok(tenantPackageService.config(tenantId));
    }

    @PostMapping("/preview")
    @PreAuthorize("hasAuthority('system:tenant:assign-package')")
    public R<TenantPackagePreviewVO> preview(@PathVariable("tenantId") long tenantId,
                                             @RequestBody TenantPackageBindCmd cmd) {
        return R.ok(tenantPackageService.preview(tenantId, cmd));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:tenant:assign-package')")
    public R<TenantPackagePreviewVO> bind(@PathVariable("tenantId") long tenantId,
                                          @RequestBody TenantPackageBindCmd cmd) {
        return R.ok(tenantPackageService.bind(tenantId, cmd));
    }
}
