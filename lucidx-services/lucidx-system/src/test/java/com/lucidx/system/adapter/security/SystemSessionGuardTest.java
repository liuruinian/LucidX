package com.lucidx.system.adapter.security;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.TenantQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SystemSessionGuardTest {
    final TenantQueryService tenants = mock(TenantQueryService.class);
    final SystemSessionGuard guard = new SystemSessionGuard(tenants);

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.clear();
    }

    @Test
    void freshSessionRequiredEvenOnUnscopedManagementEndpoints() {
        snapshot("ACTIVE", 4L, "ROW");
        rejected(ErrorCode.TENANT_REQUIRED);
        TenantContextHolder.set(LxTenant.of(9L, "tenant", IsolationMode.ROW, 4));
        rejected(ErrorCode.UNAUTHORIZED);
        authenticate(9, null);
        rejected(ErrorCode.SESSION_VERSION_MISMATCH);
        authenticate(9, 3L);
        rejected(ErrorCode.SESSION_VERSION_MISMATCH);
        authenticate(10, 4L);
        rejected(ErrorCode.FORBIDDEN);
        authenticate(9, 4L);
        assertThat(guard.preHandle(null, null, this)).isTrue();
        snapshot("ACTIVE", 5L, "ROW");
        rejected(ErrorCode.SESSION_VERSION_MISMATCH);
        snapshot("DISABLED", 4L, "ROW");
        rejected(ErrorCode.TENANT_DISABLED);
        snapshot("ACTIVE", 4L, "SCHEMA");
        rejected(ErrorCode.FORBIDDEN);
        snapshot("ACTIVE", 4L, "ROW");
        TenantContextHolder.set(LxTenant.platformWide(9L, "tenant", 4));
        rejected(ErrorCode.FORBIDDEN);
    }

    private void snapshot(String status, long version, String mode) {
        when(tenants.snapshotById(9)).thenReturn(new TenantInfoDTO(9L, "tenant", "租户", "ENTERPRISE",
            mode, null, null, status, null, version));
    }

    private void rejected(ErrorCode code) {
        assertThatThrownBy(() -> guard.preHandle(null, null, this))
            .isInstanceOfSatisfying(ServiceException.class, ex -> assertThat(ex.getCode()).isEqualTo(code.getCode()));
    }

    private void authenticate(long id, Long version) {
        var jwt = Jwt.withTokenValue("fixture").header("alg", "RS256")
            .subject("15").claim("tenant_id", id).claim("tenant_code", "tenant").claim("isolation", "ROW");
        if (version != null) {
            jwt.claim("tsv", version);
        }
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt.build(), List.of()));
    }
}
