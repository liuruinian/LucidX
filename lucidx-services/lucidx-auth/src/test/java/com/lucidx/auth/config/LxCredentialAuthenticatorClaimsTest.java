package com.lucidx.auth.config;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import com.lucidx.api.system.RemotePermissionService;
import com.lucidx.api.system.RemoteTenantService;
import com.lucidx.api.system.RemoteUserService;
import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.auth.audit.AuthAuditService;
import com.lucidx.common.core.R;
import com.lucidx.common.core.constant.LxConstants;
import org.junit.jupiter.api.Test;

import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LxCredentialAuthenticatorClaimsTest {

	@Test
	void accessTokenClaimsIncludeTheUserSessionVersion() {
		RemoteTenantService tenants = mock(RemoteTenantService.class);
		RemoteUserService users = mock(RemoteUserService.class);
		RemotePermissionService permissions = mock(RemotePermissionService.class);
		AuthAuditService audit = mock(AuthAuditService.class);
		PasswordEncoder encoder = mock(PasswordEncoder.class);
		when(encoder.encode(anyString())).thenReturn("dummy");
		when(encoder.matches("Passw0rd!", "hash")).thenReturn(true);
		TenantInfoDTO tenant = new TenantInfoDTO(1L, "acme", "Acme", "ENTERPRISE", "ROW", null, null,
				"ACTIVE", OffsetDateTime.parse("2026-12-31T00:00:00Z"), 2L);
		UserAuthSnapshotDTO user = new UserAuthSnapshotDTO(3L, 1L, "acme", "alice", "Alice", "hash", "ACTIVE");
		PermissionSnapshotDTO snapshot = new PermissionSnapshotDTO(3L, 1L, "acme", List.of("ROLE_USER"),
				List.of("system:user:list"), 2L, 7L);
		when(tenants.findByCode("acme")).thenReturn(R.ok(tenant));
		when(users.findForAuthentication("acme", "alice")).thenReturn(R.ok(user));
		when(permissions.loadSnapshot(1L, 3L)).thenReturn(R.ok(snapshot));
		LxCredentialAuthenticator authenticator = new LxCredentialAuthenticator(tenants, users, permissions,
				encoder, Clock.fixed(Instant.parse("2026-12-24T00:00:00Z"), ZoneOffset.UTC), audit);

		LxCredentialAuthenticator.AuthenticatedCredential result =
				authenticator.authenticate("acme", "alice", "Passw0rd!");

		assertThat(result.claims()).containsEntry(LxConstants.CLAIM_TSV, 2L)
				.containsEntry(LxConstants.CLAIM_USER_TSV, 7L);
	}
}
