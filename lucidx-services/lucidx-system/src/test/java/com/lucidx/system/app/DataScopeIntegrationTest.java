package com.lucidx.system.app;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.DataScopeTable;
import com.lucidx.common.security.jwt.LxJwtAuthenticationConverter;
import com.lucidx.common.security.property.LxSecurityProperties;
import com.lucidx.common.security.tenant.ClaimBasedTenantResolver;
import com.lucidx.common.security.tenant.TenantContextFilter;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.*;
import com.lucidx.system.app.service.*;
import com.lucidx.system.fixture.datascope.DataScopeDocumentMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 真实 PG、真实租户改写、签名 JWT 与唯一权限转换器，不 mock 隔离或 JWT authorities。
 */
@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
@Import(DataScopeIntegrationTest.Fixture.class)
class DataScopeIntegrationTest extends AbstractPersistenceIntegrationTest {
    private static final long TENANT = 9801, OTHER_TENANT = 9802, ORG = 9811, OTHER_ORG = 9812;
    private static final long PRIMARY = 9821, CHILD = 9822, PART_TIME = 9823;
    private static final LxTenant A = LxTenant.of(TENANT, "scope-a", IsolationMode.ROW, 0);
    private static final RSAKey KEY = key();
    @Autowired
    UserCommandService users;
    @Autowired
    RoleCommandService roles;
    @Autowired
    RoleQueryService roleQueries;
    @Autowired
    PermissionQueryService permissions;
    @Autowired
    DataScopeQueryService scopes;
    @Autowired
    UserMembershipService memberships;
    @Autowired
    TenantResourceService pools;
    @Autowired
    DataScopeDocumentMapper documents;
    @Autowired
    MybatisPlusInterceptor interceptor;
    @Autowired
    PlatformTransactionManager transactions;
    private long userId, roleId;

    private static UserCreateCmd user(String name) {
        var cmd = new UserCreateCmd();
        cmd.setUsername(name);
        cmd.setPassword("OnlyTest_38!");
        return cmd;
    }

    private static RoleCreateCmd role(String code, String scope) {
        var cmd = new RoleCreateCmd();
        cmd.setRoleCode(code);
        cmd.setRoleName("权限角色");
        cmd.setDataScope(scope);
        return cmd;
    }

    private static void denied(Runnable action) {
        assertThatThrownBy(action::run).satisfies(error -> {
            Throwable root = error;
            while (root.getCause() != null) root = root.getCause();
            assertThat(root).isInstanceOf(ServiceException.class);
            assertThat(((ServiceException) root).getCode()).isIn(ErrorCode.FORBIDDEN.getCode(), ErrorCode.SESSION_VERSION_MISMATCH.getCode(), ErrorCode.TENANT_REQUIRED.getCode());
        });
    }

    private static RSAKey key() {
        try {
            return new RSAKeyGenerator(2048).generate();
        } catch (Exception ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    @BeforeEach
    void prepare() {
        jdbcTemplate.execute("create table if not exists a2_document(id bigint primary key,tenant_id bigint not null,owner_user_id bigint not null,owner_dept_id bigint,owner_org_id bigint,title text,state text)");
        jdbcTemplate.execute("truncate a2_document,lx_sys_role_scope_organization,lx_sys_role_scope_department,lx_sys_user_post,lx_sys_user_department,lx_sys_user_role,lx_sys_role_resource,lx_sys_role,lx_sys_user,lx_sys_post,lx_sys_department,lx_sys_organization");
        for (long tenant : List.of(TENANT, OTHER_TENANT))
            jdbcTemplate.update("insert into lx_sys_tenant(id,tenant_code,tenant_name,tenant_type) values(?,?,?,'ENTERPRISE') on conflict(id) do update set session_version=0,status='ACTIVE'", tenant, "scope-" + (tenant == TENANT ? "a" : "b"), "权限测试租户");
        for (long org : List.of(ORG, OTHER_ORG))
            jdbcTemplate.update("insert into lx_sys_organization(id,tenant_id,organization_code,organization_name) values(?,?,?,?)", org, TENANT, "org" + org, "组织" + org);
        department(PRIMARY, ORG, 0);
        department(CHILD, ORG, PRIMARY);
        department(PART_TIME, OTHER_ORG, 0);
        userId = as(() -> users.create(user("scope-user")));
        roleId = as(() -> roles.create(role("SCOPE_SELF", "SELF")));
        long unrelatedAll = as(() -> roles.create(role("SCOPE_UNRELATED", "ALL")));
        as(() -> roles.assignResources(roleId, List.of(1200L)));
        as(() -> roles.assignResources(unrelatedAll, List.of(1300L)));
        as(() -> {
            var cmd = new UserRoleCmd();
            cmd.setRoleIds(List.of(roleId, unrelatedAll));
            users.bindRoles(userId, cmd);
            return null;
        });
        as(() -> {
            memberships.replace(userId, new UserMembershipCmd(PRIMARY, List.of(PRIMARY, PART_TIME), List.of()));
            return null;
        });
        pools.grant(TENANT, List.of(1200L, 1300L));
        row(1, TENANT, userId, PRIMARY, ORG, "OPEN");
        row(2, TENANT, userId + 1, PRIMARY, ORG, "OPEN");
        row(3, TENANT, userId + 1, CHILD, ORG, "OPEN");
        row(4, TENANT, userId + 1, PART_TIME, OTHER_ORG, "OPEN");
        row(5, TENANT, userId + 1, null, null, "OPEN");
        row(6, OTHER_TENANT, userId, PRIMARY, ORG, "OPEN");
        row(7, TENANT, userId, PRIMARY, ORG, "CLOSED");
    }

    @Test
    void selfAndUnrelatedAllCannotExpandReadWriteOrStats() {
        authenticated(() -> {
            assertThat(documents.list()).containsExactly(1L);
            assertThat(documents.count()).isEqualTo(1);
            var page = documents.page(new Page<>(1, 1));
            assertThat(page.getTotal()).isEqualTo(1);
            assertThat(page.getRecords()).containsExactly(1L);
            assertThat(documents.detail(2)).isNull();
            assertThat(documents.detail(6)).isNull();
            assertThat(documents.update(2, "无权修改")).isZero();
            assertThat(documents.update(6, "跨租户")).isZero();
            assertThat(documents.batchUpdate()).isEqualTo(1);
            assertThat(documents.batchDelete()).isEqualTo(1);
            return null;
        });
        assertThat(jdbcTemplate.queryForObject("select count(*) from a2_document where id=6", Long.class)).isEqualTo(1);
        assertThat(interceptor.getInterceptors()).extracting(it -> it.getClass().getSimpleName())
            .containsExactly("LxTenantIgnoreInnerInterceptor", "TenantLineInnerInterceptor", "LxDataScopeInnerInterceptor", "PaginationInnerInterceptor");
    }

    @Test
    void deptUsesPrimaryAndNotPartTime() {
        change("DEPT", List.of(), List.of());
        assertThat(authenticated(documents::list)).containsExactly(1L, 2L);
        assertThat(policy("system:user:list").departmentIds()).containsExactly(PRIMARY);
    }

    @Test
    void departmentTreeIncludesOnlyActiveDescendants() {
        change("DEPT_TREE", List.of(), List.of());
        assertThat(authenticated(documents::list)).containsExactly(1L, 2L, 3L);
        jdbcTemplate.update("update lx_sys_department set status='DISABLED' where id=?", PRIMARY);
        assertThat(policy("system:user:list").departmentIds()).isEmpty();
        assertThat(authenticated(documents::list)).isEmpty();
    }

    @Test
    void customDepartmentIsExplicitAndDoesNotExpandTree() {
        change("CUSTOM", List.of(), List.of(PRIMARY));
        assertThat(authenticated(documents::list)).containsExactly(1L, 2L);
        assertThat(as(() -> roleQueries.detail(roleId)).getScopeDepartmentIds()).containsExactly(PRIMARY);
    }

    @Test
    void customOrganizationsUnionWithExplicitDepartment() {
        change("CUSTOM", List.of(OTHER_ORG), List.of(CHILD));
        assertThat(authenticated(documents::list)).containsExactly(3L, 4L);
        denied(() -> authenticated(() -> documents.create(8, "不在创建归属内")));
    }

    @Test
    void allIsStillTenantBoundEvenWhenTenantIgnore() {
        change("ALL", List.of(), List.of());
        assertThat(authenticated(documents::list)).containsExactly(1L, 2L, 3L, 4L, 5L);
        assertThat(authenticated(documents::tenantIgnore)).containsExactly(1L, 2L, 3L, 4L, 5L);
    }

    @Test
    void createUsesVerifiedSubjectAndPrimaryOwnership() {
        assertThat(authenticated(() -> documents.create(8, "服务端归属"))).isEqualTo(1);
        var row = jdbcTemplate.queryForMap("select * from a2_document where id=8");
        assertThat(row).containsEntry("tenant_id", TENANT).containsEntry("owner_user_id", userId)
            .containsEntry("owner_dept_id", PRIMARY).containsEntry("owner_org_id", ORG);
        denied(() -> authenticated(() -> documents.forgedOwner(9, userId + 1)));
        denied(() -> authenticated(documents::transfer));
    }

    @Test
    void unsupportedAndUndeclaredSqlFailClosed() {
        denied(() -> authenticated(documents::unsupported));
        denied(() -> authenticated(documents::undeclared));
        denied(documents::list);
    }

    @Test
    void evenAnAuthenticatedPlatformWideViewCannotReadOrChangeControlledRows() {
        var platform = LxTenant.platformWide(1L, "platform", 0);
        authenticated(() -> {
            TenantContextHolder.runWith(platform, () -> {
                denied(documents::list);
                denied(() -> documents.update(1, "不允许的平台写入"));
            });
            assertThat(documents.list()).containsExactly(1L);
            return null;
        });
        denied(documents::list);
        assertThat(TenantContextHolder.getOrNull()).isNull();
    }

    @Test
    void cursorExportUsesSamePolicy() {
        List<Long> ids = authenticated(() -> new TransactionTemplate(transactions).execute(status -> {
            try (var cursor = documents.export()) {
                var exported = new ArrayList<Long>();
                cursor.forEach(exported::add);
                return exported;
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }));
        assertThat(ids).containsExactly(1L);
    }

    @Test
    void strategyChangesInvalidateOldVersionAndIdempotentUpdatesDoNot() {
        long before = version();
        change("DEPT_TREE", List.of(), List.of());
        assertThat(version()).isEqualTo(before + 1);
        denied(() -> authenticated(before, TENANT, userId, documents::list));
        long current = version();
        change("DEPT_TREE", List.of(), List.of());
        assertThat(version()).isEqualTo(current);
        var cmd = update("DEPT_TREE", List.of(), List.of());
        cmd.setRoleName("仅改显示名称");
        as(() -> {
            roles.update(cmd);
            return null;
        });
        assertThat(version()).isEqualTo(current);
    }

    @Test
    void disabledRoleAndMissingOperationDoNotContribute() {
        var cmd = update("ALL", List.of(), List.of());
        cmd.setStatus("DISABLED");
        as(() -> {
            roles.update(cmd);
            return null;
        });
        assertThat(policy("system:user:list").denied()).isTrue();
        assertThat(policy("missing:operation").denied()).isTrue();
    }

    @Test
    void crossTenantCustomAndSubjectAreRejectedAtomically() {
        jdbcTemplate.update("insert into lx_sys_organization(id,tenant_id,organization_code,organization_name) values(9900,?,'FOREIGN','其他租户组织')", OTHER_TENANT);
        long before = version();
        assertThatThrownBy(() -> change("CUSTOM", List.of(9900L), List.of())).isInstanceOf(ServiceException.class);
        assertThat(version()).isEqualTo(before);
        assertThat(as(() -> roleQueries.detail(roleId)).getDataScope()).isEqualTo("SELF");
        denied(() -> authenticated(version(), OTHER_TENANT, userId, documents::list));
    }

    @Test
    void noPrimaryDepartmentDoesNotFallBackToAll() {
        as(() -> {
            memberships.replace(userId, new UserMembershipCmd(null, List.of(), List.of()));
            return null;
        });
        change("DEPT", List.of(), List.of());
        assertThat(policy("system:user:list").denied()).isTrue();
        assertThat(authenticated(documents::list)).isEmpty();
        denied(() -> authenticated(() -> documents.create(8, "缺归属")));
    }

    @Test
    void emptyCustomIsDenyAndPoolRevocationRemovesEligibility() {
        change("CUSTOM", List.of(), List.of());
        assertThat(policy("system:user:list").denied()).isTrue();
        change("ALL", List.of(), List.of());
        pools.grant(TENANT, List.of(1300L));
        assertThat(policy("system:user:list").denied()).isTrue();
    }

    private com.lucidx.common.permission.DataScopePolicy policy(String operation) {
        return scopes.snapshot(TENANT, userId, version(), operation);
    }

    private void change(String scope, List<Long> orgs, List<Long> depts) {
        as(() -> {
            roles.update(update(scope, orgs, depts));
            return null;
        });
    }

    private RoleUpdateCmd update(String scope, List<Long> orgs, List<Long> depts) {
        var cmd = new RoleUpdateCmd();
        cmd.setId(roleId);
        cmd.setRoleName("权限角色");
        cmd.setDataScope(scope);
        cmd.setScopeOrganizationIds(orgs);
        cmd.setScopeDepartmentIds(depts);
        cmd.setStatus("ACTIVE");
        return cmd;
    }

    private long version() {
        return jdbcTemplate.queryForObject("select session_version from lx_sys_tenant where id=?", Long.class, TENANT);
    }

    private void department(long id, long org, long parent) {
        jdbcTemplate.update("insert into lx_sys_department(id,tenant_id,organization_id,parent_id,department_code,department_name) values(?,?,?,?,?,?)", id, TENANT, org, parent, "dept" + id, "部门" + id);
    }

    private void row(long id, long tenant, long owner, Long dept, Long org, String state) {
        jdbcTemplate.update("insert into a2_document values(?,?,?,?,?,'测试记录',?)", id, tenant, owner, dept, org, state);
    }

    private <T> T as(Supplier<T> action) {
        return TenantContextHolder.callWith(A, action);
    }

    private <T> T authenticated(Supplier<T> action) {
        return authenticated(version(), TENANT, userId, action);
    }

    private <T> T authenticated(long version, long tenant, long subject, Supplier<T> action) {
        try {
            var snapshot = permissions.snapshot(TENANT, userId);
            var claims = new JWTClaimsSet.Builder().subject(String.valueOf(subject)).issueTime(Date.from(Instant.now()))
                .expirationTime(Date.from(Instant.now().plusSeconds(60))).claim("tenant_id", tenant)
                .claim("tenant_code", "scope-a").claim("tsv", version).claim("permissions", snapshot.permissions()).claim("roles", snapshot.roles()).build();
            var signed = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
            signed.sign(new RSASSASigner(KEY));
            var jwt = NimbusJwtDecoder.withPublicKey(KEY.toRSAPublicKey()).build().decode(signed.serialize());
            var properties = new LxSecurityProperties();
            SecurityContextHolder.getContext().setAuthentication(new LxJwtAuthenticationConverter(properties).convert(jwt));
            var result = new AtomicReference<T>();
            new TenantContextFilter(new ClaimBasedTenantResolver(properties), properties)
                .doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), (request, response) -> result.set(action.get()));
            assertThat(TenantContextHolder.getOrNull()).isNull();
            return result.get();
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        } finally {
            SecurityContextHolder.clearContext();
            TenantContextHolder.clear();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixture {
        @Bean
        DataScopeTable documentTable() {
            return DataScopeTable.standard("a2_document");
        }

        @Bean
        DataScopeDocumentMapper documentMapper(SqlSessionFactory factory, SqlSessionTemplate template) {
            if (!factory.getConfiguration().hasMapper(DataScopeDocumentMapper.class))
                factory.getConfiguration().addMapper(DataScopeDocumentMapper.class);
            return template.getMapper(DataScopeDocumentMapper.class);
        }
    }
}
