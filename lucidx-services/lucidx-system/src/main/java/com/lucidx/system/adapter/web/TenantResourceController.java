package com.lucidx.system.adapter.web;

import com.lucidx.common.core.R;
import com.lucidx.system.app.dto.TenantResourcePoolCmd;
import com.lucidx.system.app.service.TenantResourceService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 企业权限池管理接口（挂在租户下）。
 *
 * <p>池子是租户可用资源的上限，由平台管理员维护；租户内的角色授权不能越过它。</p>
 */
@RestController
@RequestMapping("/system/tenant/{tenantId}/resources")
@Validated
public class TenantResourceController {

    private final TenantResourceService tenantResourceService;

    public TenantResourceController(TenantResourceService tenantResourceService) {
        this.tenantResourceService = tenantResourceService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('system:tenant:list')")
    public R<List<Long>> pool(@PathVariable("tenantId") long tenantId) {
        return R.ok(List.copyOf(tenantResourceService.poolResourceIds(tenantId)));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:tenant:update')")
    public R<Integer> grant(@PathVariable("tenantId") long tenantId,
                            @Valid @RequestBody TenantResourcePoolCmd cmd) {
        return R.ok(tenantResourceService.grant(tenantId, cmd.getResourceIds()));
    }
}
