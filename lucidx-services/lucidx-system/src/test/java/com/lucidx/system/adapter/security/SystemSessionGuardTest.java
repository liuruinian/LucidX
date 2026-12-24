package com.lucidx.system.adapter.security;

import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.TenantQueryService;
import com.lucidx.system.app.service.UserQueryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SystemSessionGuardTest {

	private final TenantQueryService tenants = mock(TenantQueryService.class);

	private final UserQueryService users = mock(UserQueryService.class);

	@AfterEach
	void clearContext() {
		TenantContextHolder.clear();
		SecurityContextHolder.clearContext();
	}

	@Test
	void missingUserVersionIsAcceptedWhenCurrentVersionIsZero() {
		prepare(0L, null);

		assertThat(new SystemSessionGuard(this.tenants, this.users).preHandle(
				new MockHttpServletRequest(), new MockHttpServletResponse(), new Object())).isTrue();
	}

	@Test
	void staleUserVersionIsRejected() {
		prepare(1L, 0L);

		assertThatThrownBy(() -> new SystemSessionGuard(this.tenants, this.users).preHandle(
				new MockHttpServletRequest(), new MockHttpServletResponse(), new Object()))
				.isInstanceOf(ServiceException.class)
				.extracting(failure -> ((ServiceException) failure).getCode())
				.isEqualTo(ErrorCode.SESSION_VERSION_MISMATCH.getCode());
	}

	private void prepare(long currentUserVersion, Long tokenUserVersion) {
		TenantInfoDTO tenant = new TenantInfoDTO(1L, "acme", "Acme", "ENTERPRISE", "ROW", null, null,
				"ACTIVE", null, 0L);
		when(this.tenants.snapshotById(1L)).thenReturn(tenant);
		when(this.users.userSessionVersion(2L)).thenReturn(currentUserVersion);
		Jwt.Builder builder = Jwt.withTokenValue("token")
				.header("alg", "none")
				.subject("2")
				.claim(LxConstants.CLAIM_TENANT_ID, 1L)
				.claim(LxConstants.CLAIM_TENANT_CODE, "acme")
				.claim(LxConstants.CLAIM_ISOLATION, "ROW")
				.claim(LxConstants.CLAIM_TSV, 0L);
		if (tokenUserVersion != null) {
			builder.claim(LxConstants.CLAIM_USER_TSV, tokenUserVersion);
		}
		Jwt jwt = builder.build();
		SecurityContextHolder.getContext().setAuthentication(
				new JwtAuthenticationToken(jwt, java.util.List.of()));
		TenantContextHolder.set(LxTenant.of(1L, "acme", IsolationMode.ROW, 0L));
	}
}
