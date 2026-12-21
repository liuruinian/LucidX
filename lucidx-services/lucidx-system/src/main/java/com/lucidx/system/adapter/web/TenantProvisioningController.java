package com.lucidx.system.adapter.web;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.lucidx.common.core.R;
import com.lucidx.system.app.dto.ProvisionTenantCmd;
import com.lucidx.system.app.service.TenantProvisioningService;
import com.lucidx.system.app.vo.ProvisioningVO;

@RestController
@RequestMapping("/system/tenant")
@ConditionalOnProperty(name = "lucidx.provisioning.enabled", havingValue = "true")
public class TenantProvisioningController {
    private final TenantProvisioningService service;

    public TenantProvisioningController(TenantProvisioningService service) {
        this.service = service;
    }

    @PostMapping("/provision")
    @PreAuthorize("hasAuthority('system:tenant:provision') and hasAuthority('system:tenant:create') "
        + "and hasAuthority('system:tenant:assign-package')")
    public R<ProvisioningVO> provision(
        @RequestHeader("Idempotency-Key") UUID requestId,
        @Valid @RequestBody ProvisionTenantCmd command
    ) {
        return R.ok(service.provision(requestId, command));
    }
}
