package com.lucidx.system.app;
import java.time.Instant;
import java.util.Date;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import com.lucidx.api.system.dto.PermissionSnapshotDTO;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.security.jwt.LxJwtAuthenticationConverter;
import com.lucidx.common.security.property.LxSecurityProperties;
import com.lucidx.common.security.tenant.ClaimBasedTenantResolver;
import com.lucidx.common.security.tenant.TenantContextFilter;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.service.PermissionQueryService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 使用独立租户、SELF 角色与服务端权限快照，不共享或截断已有用例的数据。
 */
public final class BusinessActor implements AutoCloseable {
    private final JdbcTemplate sql;

    private final PermissionQueryService permissions;

    private final long tenant = IdGenerator.nextId();

    private final long otherTenant = IdGenerator.nextId();

    private final long user = IdGenerator.nextId();

    private final long role = IdGenerator.nextId();

    public BusinessActor(JdbcTemplate sql, PermissionQueryService permissions, String prefix) {
        this.sql = sql;
        this.permissions = permissions;
        try {
            setup(prefix);
        } catch (RuntimeException failure) {
            close();
            throw failure;
        }
    }

    public long tenant() {
        return tenant;
    }

    public long otherTenant() {
        return otherTenant;
    }

    public long user() {
        return user;
    }

    public void removeFieldGrants() {
        sql.update("""
            delete from lx_sys_role_resource
            where role_id = ? and resource_id in (select id from lx_sys_resource where perms like '%:field:%')
            """, role);
    }

    public void execute(Runnable test) throws Exception {
        executeAs(permissions.snapshot(tenant, user), test);
    }

    static void executeAs(PermissionSnapshotDTO snapshot, Runnable test) throws Exception {
        Instant now = Instant.now();
        var claims = new JWTClaimsSet.Builder()
            .subject(snapshot.userId().toString())
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(120)))
            .claim("tenant_id", snapshot.tenantId())
            .claim("isolation", "ROW")
            .claim("tenant_code", snapshot.tenantCode())
            .claim("tsv", snapshot.sessionVersion())
            .claim("permissions", snapshot.permissions())
            .claim("roles", snapshot.roles())
            .build();
        RSAKey key = new RSAKeyGenerator(2048).generate();
        var signed = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        signed.sign(new RSASSASigner(key));
        var jwt = NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey())
            .build()
            .decode(signed.serialize());

        var properties = new LxSecurityProperties();
        var authentication = new LxJwtAuthenticationConverter(properties).convert(jwt);
        var filter = new TenantContextFilter(new ClaimBasedTenantResolver(properties), properties);
        var response = new MockHttpServletResponse();
        try {
            SecurityContextHolder.getContext().setAuthentication(authentication);
            filter.doFilter(new MockHttpServletRequest(), response, (request, reply) -> test.run());
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(TenantContextHolder.getOrNull()).isNull();
        } finally {
            SecurityContextHolder.clearContext();
            TenantContextHolder.clear();
        }
    }

    @Override
    public void close() {
        sql.update("delete from lx_sys_user_role where user_id = ?", user);
        sql.update("delete from lx_sys_role_resource where role_id = ?", role);
        sql.update("delete from lx_sys_tenant_resource where tenant_id = ?", tenant);
        sql.update("delete from lx_sys_role where id = ?", role);
        sql.update("delete from lx_sys_user where id = ?", user);
        sql.update("delete from lx_sys_tenant where id in (?, ?)", tenant, otherTenant);
    }

    private void setup(String prefix) {
        for (long id : new long[]{tenant, otherTenant}) {
            sql.update("""
                insert into lx_sys_tenant(id, tenant_code, tenant_name) values (?, ?, '业务隔离测试')
                """, id, "it-" + id);
        }
        sql.update("""
            insert into lx_sys_user(id, tenant_id, username, password_hash) values (?, ?, 'operator', 'disabled')
            """, user, tenant);
        sql.update("""
            insert into lx_sys_role(id, tenant_id, role_code, role_name, data_scope)
            values (?, ?, 'BUSINESS_SELF', '本人', 'SELF')
            """, role, tenant);
        sql.update("insert into lx_sys_user_role(user_id, role_id) values (?, ?)", user, role);
        sql.update("""
            insert into lx_sys_tenant_resource(tenant_id, resource_id)
            select ?, id from lx_sys_resource where perms like ? and scope = 'T' and perms not like '%:raw'
            """, tenant, prefix + ":%");
        sql.update("""
            insert into lx_sys_role_resource(role_id, resource_id)
            select ?, resource_id from lx_sys_tenant_resource where tenant_id = ?
            """, role, tenant);
    }
}
