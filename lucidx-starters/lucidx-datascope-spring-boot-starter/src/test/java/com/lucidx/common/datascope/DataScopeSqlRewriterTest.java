package com.lucidx.common.datascope;

import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopeTable;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataScopeSqlRewriterTest {
    private final DataScopeSqlRewriter rewriter = new DataScopeSqlRewriter();
    private final DataScopeTable table = DataScopeTable.standard("orders");
    private final DataScopePolicy self = new DataScopePolicy(1L, 2L, 3L, "order:read", false, true, Set.of(), Set.of(), 7L, 8L);

    @Test
    void selfAndBusinessPredicatesIntersect() throws Exception {
        assertThat(rewrite("select * from orders o where state = 'OPEN' or priority = 1", self))
            .contains("(state = 'OPEN' OR priority = 1) AND", "o.tenant_id = 1", "o.owner_user_id = 2");
    }

    @Test
    void allNeverRemovesTenantAndEmptyPolicyRejectsRows() throws Exception {
        var all = new DataScopePolicy(1L, 2L, 3L, "order:read", true, false, Set.of(), Set.of(), null, null);
        assertThat(rewrite("select count(*) from orders", all)).contains("orders.tenant_id = 1", "1 = 1");
        assertThat(rewrite("delete from orders", DataScopePolicy.deny(1L, 2L, 3L, "order:read"))).contains("1 = 0");
    }

    @Test
    void customIsAUnionInsideTenant() throws Exception {
        var custom = new DataScopePolicy(1L, 2L, 3L, "order:read", false, false, Set.of(7L, 9L), Set.of(8L), 7L, 8L);
        assertThat(rewrite("update orders set title = ? where id in (?, ?)", custom))
            .contains("tenant_id = 1", "owner_dept_id IN (7, 9) OR orders.owner_org_id IN (8)", "id IN (?, ?)");
    }

    @Test
    void createAssignsServerOwnedColumnsAndPreservesParameters() throws Exception {
        assertThat(rewrite("insert into orders (id,title,tenant_id) values (?, ?, 1)", self))
            .contains("owner_user_id, owner_dept_id, owner_org_id", "VALUES (?, ?, 1, 2, 7, 8)");
        assertThat(rewrite("insert into orders (id,title) values (?, ?), (?, ?)", self))
            .contains("tenant_id, owner_user_id, owner_dept_id, owner_org_id", "(?, ?, 1, 2, 7, 8), (?, ?, 1, 2, 7, 8)");
    }

    @Test
    void unassignedSelfHasNullableDepartmentButStableOwner() throws Exception {
        var unassigned = new DataScopePolicy(1L, 2L, 3L, "order:read", false, true, Set.of(), Set.of(), null, null);
        assertThat(rewrite("insert into orders(id) values (?)", unassigned)).contains("2, NULL, NULL");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "select * from orders union select * from orders",
        "select * from orders where exists(select 1 from orders)",
        "select * from orders o join other p on o.id = p.id",
        "select * from orders o, other p",
        "with x as (select * from orders) select * from x",
        "update orders set title='x' from other where orders.id=other.id",
        "delete from orders using other where orders.id=other.id",
        "insert into orders(id) select id from other",
        "insert into orders(id) values(1) on conflict(id) do update set id=1",
        "update orders set owner_user_id=? where id=?",
        "update orders set tenant_id=?",
        "insert into orders(id,owner_user_id) values(1,99)",
        "insert into orders(id,tenant_id) values(1,2)",
        "select * from other.orders",
        "delete from orders returning (select id from other)",
        "truncate orders"
    })
    void unsafeSqlIsNeverSilentlyPassed(String sql) {
        assertThatThrownBy(() -> rewrite(sql, self)).isInstanceOf(com.lucidx.common.core.ServiceException.class);
    }

    @Test
    void deniedCreateFailsInsteadOfPretendingSuccess() {
        assertThatThrownBy(() -> rewrite("insert into orders(id) values(1)", DataScopePolicy.deny(1L, 2L, 3L, "order:read")))
            .hasMessage("当前操作不允许创建此归属的数据");
    }

    private String rewrite(String sql, DataScopePolicy policy) throws Exception {
        return rewriter.rewrite(CCJSqlParserUtil.parse(sql), table, policy);
    }
}
