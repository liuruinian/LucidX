package com.lucidx.integration.adapter.web;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.lucidx.common.core.R;
import com.lucidx.integration.app.IntegrationService;

@RestController
@RequestMapping("/system/integration")
public class IntegrationController {
    private final IntegrationService integrations;

    public IntegrationController(IntegrationService integrations) {
        this.integrations = integrations;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('system:integration:list') and hasAuthority('system:apikey:list')")
    public R<IntegrationService.Catalog> list() {
        return R.ok(integrations.list());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:integration:connect') and hasAuthority('system:apikey:list')"
        + " and hasAuthority('system:apikey:authorize')")
    public R<Long> connect(@Valid @RequestBody IntegrationService.Connect command) {
        return R.ok(integrations.connect(command));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:integration:revoke') and hasAuthority('system:apikey:authorize')")
    public R<Void> revoke(@PathVariable long id) {
        integrations.revoke(id);
        return R.ok();
    }
}
