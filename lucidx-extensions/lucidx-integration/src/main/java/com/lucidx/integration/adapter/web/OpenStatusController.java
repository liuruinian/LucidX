package com.lucidx.integration.adapter.web;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.lucidx.common.core.R;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.integration.app.IntegrationService;

@RestController
public class OpenStatusController {
    static final String PATH = "/open/lucidx/v1/status";

    private final IntegrationService integrations;

    public OpenStatusController(IntegrationService integrations) {
        this.integrations = integrations;
    }

    @GetMapping(PATH)
    @PreAuthorize("hasAuthority('open:integration:status')")
    public R<IntegrationService.Status> status(Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof IntegrationService.Identity identity)) {
            throw new AccessDeniedException("开放接口要求受信任的网关身份");
        }
        var tenant = LxTenant.of(identity.tenantId(), identity.tenantCode(), IsolationMode.ROW, identity.version());
        return TenantContextHolder.callWith(tenant, () -> R.ok(integrations.status(identity)));
    }
}
