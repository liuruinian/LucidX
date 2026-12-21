package com.lucidx.integration.infrastructure;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.integration.domain.IntegrationGrants;
import com.lucidx.integration.infrastructure.mapper.IntegrationMapper;

public class DatabaseGrants implements IntegrationGrants {
    private static final String ACTIVE_BINDING = """
        from apisix_ak_custom_binds b
        join lx_sys_tenant t on t.id = b.tenant_id
        join lx_sys_user u on u.id = b.user_id and u.tenant_id = b.tenant_id
        """;

    private static final String ACTIVE = """
        where b.bind_status = 1 and b.status = 1 and b.sync_status = 'SYNCED'
          and t.status = 'ACTIVE' and t.tenant_type = 'ENTERPRISE' and t.isolation_mode = 'ROW'
          and (t.expire_at is null or t.expire_at > current_timestamp) and u.status = 'ACTIVE'
        """;

    private final JdbcTemplate database;

    private final IntegrationMapper mapper;

    public DatabaseGrants(JdbcTemplate database, IntegrationMapper mapper) {
        this.database = database;
        this.mapper = mapper;
    }

    @Override
    public Optional<Binding> available(long tenantId, long keyId) {
        String sql = "select b.user_id, b.version, u.email, u.mobile " + ACTIVE_BINDING + ACTIVE
            + " and b.tenant_id = ? and b.id = ? for share of b, u, t";
        return database.query(sql, (row, index) -> new Binding(
            row.getLong("user_id"),
            row.getLong("version"),
            row.getString("email"),
            row.getString("mobile")
        ), tenantId, keyId).stream().findFirst();
    }

    @Override
    public void issue(Grant grant, long actor) {
        try {
            if (mapper.issue(grant, Long.toString(actor)) != 1) {
                throw new IllegalStateException("接入授权写入失败");
            }
        } catch (DuplicateKeyException duplicate) {
            throw new ServiceException(ErrorCode.CONFLICT, "请先撤销当前 API-Key 的接入授权", duplicate);
        }
    }

    @Override
    public List<Grant> list() {
        return mapper.list();
    }

    @Override
    public boolean revoke(long id) {
        return mapper.revoke(id) == 1;
    }

    /** 仅在认证过的 APISIX 专用入口解析身份。租户来自全局唯一 Consumer，不接收客户端租户参数。 */
    @Override
    public Optional<AuthorizedKey> resolve(String consumer) {
        String sql = "select b.tenant_id, t.tenant_code, t.session_version, g.id, g.label "
            + ACTIVE_BINDING
            + """
                join lx_integration_grant g on g.tenant_id = b.tenant_id and g.bind_id = b.id
                  and g.bound_user_id = u.id and g.bind_version = b.version
                """
            + ACTIVE + " and b.app_key = ?";
        return database.query(sql, (row, index) -> new AuthorizedKey(
            row.getLong("tenant_id"),
            row.getString("tenant_code"),
            row.getLong("session_version"),
            row.getLong("id"),
            row.getString("label")
        ), consumer).stream().findFirst();
    }
}
