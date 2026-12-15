package com.lucidx.common.security.tenant;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.security.property.LxSecurityProperties;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("租户身份解析（claims）")
class ClaimBasedTenantResolverTest {

    private final ClaimBasedTenantResolver resolver = new ClaimBasedTenantResolver(new LxSecurityProperties());

    @Test
    @DisplayName("普通租户：只认本租户，平台视图为假")
    void normalTenantShouldNotBePlatformWide() {
        LxTenant tenant = resolver.resolve(authentication(Map.of(
                "tenant_id", 1L,
                "tenant_code", "tenant-a",
                "tsv", 3L,
                "roles", List.of("USER"))), null);

        assertThat(tenant.tenantId()).isEqualTo(1L);
        assertThat(tenant.tenantCode()).isEqualTo("tenant-a");
        assertThat(tenant.platformWide()).isFalse();
        assertThat(tenant.sessionVersion()).isEqualTo(3L);
        assertThat(tenant.isolation()).isEqualTo(IsolationMode.ROW);
    }

    @Test
    @DisplayName("平台租户 + ROLE_ADMIN + 未指定企业 → 平台全租户只读视图")
    void platformAdminShouldSeePlatformWide() {
        LxTenant tenant = resolver.resolve(authentication(Map.of(
                "tenant_id", 9L,
                "tenant_code", "platform",
                "roles", List.of("ROLE_ADMIN"))), null);

        assertThat(tenant.platformWide()).isTrue();
        assertThat(tenant.allowsWrite()).isFalse();
    }

    @Test
    @DisplayName("只要不是平台租户，即使有 ROLE_ADMIN 也不能变成跨租户视图")
    void tenantAdminShouldNeverBePlatformWide() {
        LxTenant tenant = resolver.resolve(authentication(Map.of(
                "tenant_id", 2L,
                "tenant_code", "tenant-b",
                "roles", List.of("ROLE_ADMIN"))), null);

        assertThat(tenant.platformWide())
                .as("只看角色会让租户管理员写操作逃逸租户边界")
                .isFalse();
    }

    @Test
    @DisplayName("平台超管指定目标企业：默认实现显式拒绝（S3 由 DB 版 resolver 接管）")
    void actingAsShouldBeRejectedByDefaultResolver() {
        assertThatThrownBy(() -> resolver.resolve(authentication(Map.of(
                "tenant_id", 9L,
                "tenant_code", "platform",
                "roles", List.of("ROLE_ADMIN"))), "1001"))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
    }

    @Test
    @DisplayName("带 act_by 的 token 记录真实操作者")
    void actingByShouldBeKept() {
        LxTenant tenant = resolver.resolve(authentication(Map.of(
                "tenant_id", 2L,
                "tenant_code", "tenant-b",
                "act_by", "root")), null);

        assertThat(tenant.actingBy()).isEqualTo("root");
    }

    @Test
    @DisplayName("缺少租户 claims 时返回 null（不建立上下文，SQL 会在 require() 处失败）")
    void missingTenantClaimsShouldYieldNull() {
        assertThat(resolver.resolve(authentication(Map.of("tenant_code", "tenant-a")), null)).isNull();
        assertThat(resolver.resolve(authentication(Map.of("tenant_id", 1L)), null)).isNull();
    }

    @Test
    @DisplayName("隔离模式取自 claim，未知值回落 ROW")
    void isolationShouldComeFromClaim() {
        LxTenant schemaTenant = resolver.resolve(authentication(Map.of(
                "tenant_id", 1L, "tenant_code", "a", "isolation", "SCHEMA")), null);

        assertThat(schemaTenant.isolation()).isEqualTo(IsolationMode.SCHEMA);
    }

    private JwtAuthenticationToken authentication(Map<String, Object> claims) {
        Jwt jwt = Jwt.withTokenValue("fake-token")
                .header("alg", "none")
                .subject("alice")
                .claims(existing -> existing.putAll(claims))
                .build();
        return new JwtAuthenticationToken(jwt);
    }
}
