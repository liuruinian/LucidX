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
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("OIDC 身份映射本地用户认证")
class LxCredentialAuthenticatorOidcTest {

	private static final String TENANT_CODE = "acme";
	private static final String ISSUER = "https://idp.example.com";
	private static final String SUBJECT = "sub-1";
	private static final String AUDIT_SUBJECT = "oidc:" + ISSUER + "|" + SUBJECT;
	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC);

	private RemoteTenantService tenantService;
	private RemoteUserService userService;
	private RemotePermissionService permissionService;
	private AuthAuditService audit;
	private LxCredentialAuthenticator authenticator;

	private static TenantInfoDTO tenant(String status) {
		return new TenantInfoDTO(1L, TENANT_CODE, "ACME", "ENTERPRISE", "ROW", null, null,
			status, OffsetDateTime.parse("2026-12-31T00:00:00Z"), 0L);
	}

	private static UserAuthSnapshotDTO user(long userId, long tenantId, String status) {
		return new UserAuthSnapshotDTO(userId, tenantId, TENANT_CODE, "alice", "爱丽丝",
			"not-a-password-hash", status);
	}

	private static PermissionSnapshotDTO snapshot() {
		return new PermissionSnapshotDTO(1001L, 1L, TENANT_CODE,
			List.of("ROLE_USER"), List.of("system:user:list"), 2L);
	}

	private static void assertInvalidGrant(Runnable action) {
		assertThatThrownBy(action::run)
			.isInstanceOf(OAuth2AuthenticationException.class)
			.satisfies(error -> assertThat(((OAuth2AuthenticationException) error).getError().getErrorCode())
				.isEqualTo("invalid_grant"));
	}

	private static void assertServerError(Runnable action) {
		assertThatThrownBy(action::run)
			.isInstanceOf(OAuth2AuthenticationException.class)
			.satisfies(error -> assertThat(((OAuth2AuthenticationException) error).getError().getErrorCode())
				.isEqualTo("server_error"));
	}

	@BeforeEach
	void setUp() {
		this.tenantService = mock(RemoteTenantService.class);
		this.userService = mock(RemoteUserService.class);
		this.permissionService = mock(RemotePermissionService.class);
		this.audit = mock(AuthAuditService.class);
		PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
		when(passwordEncoder.encode(anyString())).thenReturn("dummy-hash");
		this.authenticator = new LxCredentialAuthenticator(
			this.tenantService, this.userService, this.permissionService, passwordEncoder, CLOCK, this.audit);
	}

	private void stubResolvedUser(UserAuthSnapshotDTO user) {
		when(this.tenantService.findByCode(TENANT_CODE)).thenReturn(R.ok(tenant("ACTIVE")));
		when(this.userService.resolveOidc(new RemoteUserService.OidcIdentity(1L, ISSUER, SUBJECT)))
			.thenReturn(R.ok(user.userId()));
		when(this.userService.findById(user.userId())).thenReturn(R.ok(user));
		when(this.permissionService.loadSnapshot(1L, user.userId())).thenReturn(R.ok(snapshot()));
	}

	@Test
	@DisplayName("绑定解析成功：按租户加载用户快照并写入权限 claims，审计仅记录摘要标识")
	void resolvedBindingShouldAuthenticateUser() {
		stubResolvedUser(user(1001L, 1L, "ACTIVE"));

		LxCredentialAuthenticator.AuthenticatedCredential result =
			this.authenticator.authenticateOidc(TENANT_CODE, ISSUER, SUBJECT);

		assertThat(result.user().userId()).isEqualTo(1001L);
		assertThat(result.user().username()).isEqualTo("alice");
		assertThat(result.claims())
			.containsEntry("tenant_id", 1L)
			.containsEntry("tenant_code", TENANT_CODE)
			.containsEntry("isolation", "ROW")
			.containsEntry("permissions", List.of("system:user:list"))
			.containsEntry("roles", List.of("ROLE_USER"))
			.containsEntry("tsv", 2L);
		verify(this.audit).credential(1L, "1001", TENANT_CODE, AUDIT_SUBJECT, true, "SUCCESS");
		verify(this.userService, never()).findForAuthentication(anyString(), anyString());
	}

	@Test
	@DisplayName("未绑定或绑定指向不存在用户：invalid_grant，审计记录失败但不泄露上游身份")
	void unboundIdentityShouldBeInvalidGrant() {
		when(this.tenantService.findByCode(TENANT_CODE)).thenReturn(R.ok(tenant("ACTIVE")));
		when(this.userService.resolveOidc(any())).thenReturn(R.ok(null));

		assertInvalidGrant(() -> this.authenticator.authenticateOidc(TENANT_CODE, ISSUER, SUBJECT));
		verify(this.audit).credential(eq(1L), isNull(), eq(TENANT_CODE), eq(AUDIT_SUBJECT), eq(false),
			eq("INVALID_CREDENTIALS"));
		verify(this.userService, never()).findById(any());

		when(this.userService.resolveOidc(any())).thenReturn(R.fail(ErrorCode.NOT_FOUND, "not bound"));
		assertInvalidGrant(() -> this.authenticator.authenticateOidc(TENANT_CODE, ISSUER, SUBJECT));
	}

	@Test
	@DisplayName("绑定用户被禁用或属于其他租户：invalid_grant")
	void inactiveOrCrossTenantUserShouldFail() {
		stubResolvedUser(user(1001L, 1L, "DISABLED"));
		assertInvalidGrant(() -> this.authenticator.authenticateOidc(TENANT_CODE, ISSUER, SUBJECT));

		stubResolvedUser(user(1001L, 2L, "ACTIVE"));
		assertInvalidGrant(() -> this.authenticator.authenticateOidc(TENANT_CODE, ISSUER, SUBJECT));
	}

	@Test
	@DisplayName("租户停用：invalid_grant 且不解析身份绑定")
	void disabledTenantShouldNotResolveBinding() {
		when(this.tenantService.findByCode(TENANT_CODE)).thenReturn(R.ok(tenant("DISABLED")));

		assertInvalidGrant(() -> this.authenticator.authenticateOidc(TENANT_CODE, ISSUER, SUBJECT));
		verify(this.userService, never()).resolveOidc(any());
	}

	@Test
	@DisplayName("身份服务或权限服务失败：失败关闭返回 server_error")
	void remoteFailureShouldFailClosed() {
		when(this.tenantService.findByCode(TENANT_CODE)).thenReturn(R.ok(tenant("ACTIVE")));
		when(this.userService.resolveOidc(any())).thenReturn(R.fail(ErrorCode.REMOTE_CALL_FAILED, "system down"));
		assertServerError(() -> this.authenticator.authenticateOidc(TENANT_CODE, ISSUER, SUBJECT));

		when(this.userService.resolveOidc(any())).thenReturn(R.ok(1001L));
		when(this.userService.findById(1001L)).thenReturn(R.ok(user(1001L, 1L, "ACTIVE")));
		when(this.permissionService.loadSnapshot(1L, 1001L))
			.thenReturn(R.fail(ErrorCode.REMOTE_CALL_FAILED, "permission down"));
		assertServerError(() -> this.authenticator.authenticateOidc(TENANT_CODE, ISSUER, SUBJECT));
	}

	@Test
	@DisplayName("issuer 或 subject 为空：直接 invalid_grant，不调用任何远端服务")
	void blankIdentityShouldBeRejectedLocally() {
		for (String[] args : new String[][]{
			{null, SUBJECT}, {" ", SUBJECT}, {ISSUER, null}, {ISSUER, "  "}
		}) {
			assertInvalidGrant(() -> this.authenticator.authenticateOidc(TENANT_CODE, args[0], args[1]));
		}
		verify(this.tenantService, never()).findByCode(anyString());
		verify(this.userService, never()).resolveOidc(any());
		verify(this.audit, never()).credential(any(), any(), any(), any(), anyBoolean(), any());
	}

	@Test
	@DisplayName("失败审计写入异常时也不会向上游透传内部原因")
	void auditFailureOnRejectedIdentityShouldBeServerError() {
		when(this.tenantService.findByCode(TENANT_CODE)).thenReturn(R.ok(tenant("ACTIVE")));
		when(this.userService.resolveOidc(any())).thenReturn(R.ok(null));
		org.mockito.Mockito.doThrow(new RuntimeException("audit down"))
			.when(this.audit).credential(any(), any(), any(), eq(AUDIT_SUBJECT), anyBoolean(), anyString());

		assertServerError(() -> this.authenticator.authenticateOidc(TENANT_CODE, ISSUER, SUBJECT));
	}
}
