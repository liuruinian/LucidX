package com.lucidx.system.app;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditJson;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.OidcBindingCmd;
import com.lucidx.system.app.service.OidcBindingService;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.vo.OidcBindingVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("OIDC 企业身份绑定端到端")
class OidcBindingServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

    private static final long TENANT_A = 9251L;
    private static final long TENANT_B = 9252L;
    private static final long USER_A1 = 92501L;
    private static final long USER_A2 = 92502L;
    private static final long USER_B1 = 92601L;
    private static final String ISSUER = "https://idp.example.com";
    private static final LxTenant A = LxTenant.of(TENANT_A, "oidc-a", IsolationMode.ROW, 0L);
    private static final LxTenant B = LxTenant.of(TENANT_B, "oidc-b", IsolationMode.ROW, 0L);
    private static final LxTenant PLATFORM = LxTenant.platformWide(1L, "platform", 0L);

    @Autowired
    OidcBindingService bindings;
    @Autowired
    UserCommandService users;

    private static OidcBindingCmd cmd(String issuer, String subject) {
        OidcBindingCmd cmd = new OidcBindingCmd();
        cmd.setIssuer(issuer);
        cmd.setSubject(subject);
        return cmd;
    }

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("truncate table lx_sys_audit_outbox, lx_sys_audit_receipt, lx_sys_audit_event, "
            + "lx_sys_oidc_binding, lx_sys_user_role, lx_sys_user_department, lx_sys_user_post, lx_sys_user");
        ensureTenant(TENANT_A, "oidc-a");
        ensureTenant(TENANT_B, "oidc-b");
        ensureTenant(1L, "platform");
        insertUser(USER_A1, TENANT_A, "oidc-alice");
        insertUser(USER_A2, TENANT_A, "oidc-bob");
        insertUser(USER_B1, TENANT_B, "oidc-carol");
    }

    @Test
    @DisplayName("绑定按租户隔离：解析只命中精确 issuer+subject，重复绑定拒绝覆盖")
    void bindAndResolveShouldBeTenantScopedAndConflictSafe() {
        inTenant(A, () -> {
            bindings.bind(USER_A1, cmd(" https://idp.example.com ", " sub-alice "));
            return null;
        });

        assertThat(bindings.resolve(TENANT_A, ISSUER, "sub-alice")).isEqualTo(USER_A1);
        assertThat(bindings.resolve(TENANT_B, ISSUER, "sub-alice")).isNull();
        assertThat(bindings.resolve(TENANT_A, ISSUER, "sub-other")).isNull();
        assertThat(bindings.resolve(TENANT_A, "https://other.example.com", "sub-alice")).isNull();

        List<OidcBindingVO> listed = inTenant(A, () -> bindings.list(USER_A1));
        assertThat(listed).hasSize(1);
        assertThat(listed.get(0).issuer()).isEqualTo(ISSUER);
        assertThat(listed.get(0).subject()).isEqualTo("sub-alice");
        assertThat(listed.get(0).createdAt()).isNotNull();

        assertThatThrownBy(() -> inTenant(A, () -> {
            bindings.bind(USER_A2, cmd(ISSUER, "sub-alice"));
            return null;
        })).isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.CONFLICT.getCode());
        assertThat(bindings.resolve(TENANT_A, ISSUER, "sub-alice")).isEqualTo(USER_A1);

        inTenant(A, () -> {
            bindings.bind(USER_A2, cmd(ISSUER, "sub-bob"));
            return null;
        });
        inTenant(B, () -> {
            bindings.bind(USER_B1, cmd(ISSUER, "sub-alice"));
            return null;
        });
        assertThat(bindings.resolve(TENANT_A, ISSUER, "sub-bob")).isEqualTo(USER_A2);
        assertThat(bindings.resolve(TENANT_B, ISSUER, "sub-alice")).isEqualTo(USER_B1);

        List<String> outbox = outboxJson();
        assertThat(outbox).isNotEmpty();
        List<AuditEvent> events = outbox.stream().map(AuditJson::decode).toList();
        assertThat(events).filteredOn(event -> event.operation().equals("system:user:bind-oidc")
                && event.outcome() == AuditEvent.Outcome.SUCCESS)
            .hasSize(3)
            .allSatisfy(event -> {
                assertThat(event.targetType()).isEqualTo("USER");
                assertThat(event.targetId()).isIn(String.valueOf(USER_A1), String.valueOf(USER_A2), String.valueOf(USER_B1));
            });
        assertThat(events).filteredOn(event -> event.operation().equals("system:user:bind-oidc")
                && event.outcome() == AuditEvent.Outcome.FAILURE)
            .hasSize(1);
        assertThat(outbox).noneMatch(json -> json.contains("sub-alice") || json.contains("sub-bob"));
    }

    @Test
    @DisplayName("跨租户读写被拒绝；平台全租户视图不能直接写/读其他租户绑定")
    void crossTenantAndPlatformViewShouldBeDenied() {
        assertThatThrownBy(() -> inTenant(A, () -> {
            bindings.list(USER_B1);
            return null;
        })).isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.NOT_FOUND.getCode());
        assertThatThrownBy(() -> inTenant(A, () -> {
            bindings.bind(USER_B1, cmd(ISSUER, "sub-carol"));
            return null;
        })).isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.NOT_FOUND.getCode());
        assertThat(bindings.resolve(TENANT_B, ISSUER, "sub-carol")).isNull();

        assertThatThrownBy(() -> TenantContextHolder.callWith(PLATFORM, () -> {
            bindings.bind(USER_A1, cmd(ISSUER, "sub-alice"));
            return null;
        })).isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.CROSS_TENANT_DENIED.getCode());
        assertThatThrownBy(() -> inTenant(PLATFORM, () -> {
            bindings.list(USER_A1);
            return null;
        })).isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.NOT_FOUND.getCode());

        inTenant(LxTenant.actingAs(A, "20002"), () -> {
            bindings.bind(USER_A1, cmd(ISSUER, "sub-alice"));
            return null;
        });
        assertThat(bindings.resolve(TENANT_A, ISSUER, "sub-alice")).isEqualTo(USER_A1);
    }

    @Test
    @DisplayName("解绑必须精确匹配当前用户；不存在的绑定返回 NOT_FOUND")
    void unbindShouldRequireExactBinding() {
        inTenant(A, () -> {
            bindings.bind(USER_A1, cmd(ISSUER, "sub-alice"));
            return null;
        });

        assertThatThrownBy(() -> inTenant(A, () -> {
            bindings.unbind(USER_A1, ISSUER, "missing");
            return null;
        })).isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.NOT_FOUND.getCode());
        assertThatThrownBy(() -> inTenant(A, () -> {
            bindings.unbind(USER_A2, ISSUER, "sub-alice");
            return null;
        })).isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.NOT_FOUND.getCode());

        inTenant(A, () -> {
            bindings.unbind(USER_A1, ISSUER, "sub-alice");
            return null;
        });
        assertThat(bindings.resolve(TENANT_A, ISSUER, "sub-alice")).isNull();
        assertThat(inTenant(A, () -> bindings.list(USER_A1))).isEmpty();
    }

    @Test
    @DisplayName("非法 issuer/subject 参数被拒绝，不产生绑定")
    void invalidIdentityShouldBeRejected() {
        for (String issuer : List.of("", " ", "http://idp.example.com", "https://user@idp.example.com",
            "https://idp.example.com?x=1", "https://idp.example.com#f", "not a uri")) {
            assertThatThrownBy(() -> inTenant(A, () -> {
                bindings.bind(USER_A1, cmd(issuer, "sub-1"));
                return null;
            })).isInstanceOf(ServiceException.class)
                .extracting(error -> ((ServiceException) error).getCode())
                .isEqualTo(ErrorCode.PARAM_INVALID.getCode());
        }
        for (String subject : List.of(" ", "x".repeat(256), "bad\u0000subject", "bad\nsubject")) {
            assertThatThrownBy(() -> inTenant(A, () -> {
                bindings.bind(USER_A1, cmd(ISSUER, subject));
                return null;
            })).isInstanceOf(ServiceException.class)
                .extracting(error -> ((ServiceException) error).getCode())
                .isEqualTo(ErrorCode.PARAM_INVALID.getCode());
        }
        assertThatThrownBy(() -> inTenant(A, () -> {
            bindings.bind(USER_A1, null);
            return null;
        })).isInstanceOf(ServiceException.class)
            .extracting(error -> ((ServiceException) error).getCode())
            .isEqualTo(ErrorCode.PARAM_INVALID.getCode());
        assertThat(jdbcTemplate.queryForObject("select count(*) from lx_sys_oidc_binding", Long.class)).isZero();
    }

    @Test
    @DisplayName("删除用户时同事务清理企业身份绑定")
    void deletingUserShouldRemoveBindings() {
        inTenant(A, () -> {
            bindings.bind(USER_A1, cmd(ISSUER, "sub-alice"));
            return null;
        });
        assertThat(bindings.resolve(TENANT_A, ISSUER, "sub-alice")).isEqualTo(USER_A1);

        inTenant(A, () -> {
            users.delete(USER_A1);
            return null;
        });

        assertThat(jdbcTemplate.queryForObject(
            "select count(*) from lx_sys_oidc_binding where user_id = ?", Long.class, USER_A1)).isZero();
        assertThat(bindings.resolve(TENANT_A, ISSUER, "sub-alice")).isNull();
    }

    private void insertUser(long id, long tenantId, String username) {
        jdbcTemplate.update("insert into lx_sys_user(id,tenant_id,username,password_hash,nickname,status) "
            + "values(?,?,?,?,?,'ACTIVE')", id, tenantId, username, "not-a-password-hash", username);
    }

    private void ensureTenant(long id, String code) {
        jdbcTemplate.update("insert into lx_sys_tenant(id,tenant_code,tenant_name,tenant_type) "
                + "values(?,?,?,'ENTERPRISE') on conflict (id) do update set tenant_code=excluded.tenant_code",
            id, code, code);
    }

    private List<String> outboxJson() {
        return jdbcTemplate.queryForList(
            "select event_json::text from lx_sys_audit_outbox order by created_at,event_id", String.class);
    }

    private <T> T inTenant(LxTenant tenant, Supplier<T> action) {
        return TenantContextHolder.callWith(tenant, action);
    }
}
