package com.lucidx.common.datascope;

import com.baomidou.mybatisplus.core.toolkit.PluginUtils;
import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;
import com.lucidx.common.permission.DataScope;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopePolicyProvider;
import com.lucidx.common.permission.DataScopeTable;
import com.lucidx.common.tenant.TenantContextHolder;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;

import java.sql.Connection;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 在租户之后、分页之前执行；受控表未声明操作、无策略或无法解析时均拒绝。
 */
public class LxDataScopeInnerInterceptor implements InnerInterceptor {
    private static final String APPLIED_KEY = "__lx_data_scope_applied";
    private static final Object APPLIED = new Object();
    private final DataScopePolicyProvider provider;
    private final Map<String, DataScopeTable> tables;
    private final Map<String, Pattern> references;
    private final Map<String, String> operations = new ConcurrentHashMap<>();
    private final DataScopeSqlRewriter rewriter = new DataScopeSqlRewriter();

    public LxDataScopeInnerInterceptor(DataScopePolicyProvider provider, Collection<DataScopeTable> tables) {
        this.provider = provider;
        this.tables = tables.stream().collect(Collectors.toUnmodifiableMap(DataScopeTable::table, table -> table));
        this.references = this.tables.keySet().stream().collect(Collectors.toUnmodifiableMap(table -> table,
            table -> Pattern.compile("(?i)(?<![a-z0-9_])" + Pattern.quote(table) + "(?![a-z0-9_])")));
    }

    @Override
    public void beforeQuery(Executor executor, MappedStatement ms, Object parameter, RowBounds rowBounds,
                            ResultHandler resultHandler, BoundSql boundSql) {
        rewrite(ms, boundSql);
    }

    @Override
    public void beforePrepare(StatementHandler handler, Connection connection, Integer transactionTimeout) {
        var statement = PluginUtils.mpStatementHandler(handler);
        // queryCursor 不走 Executor.query；在 JDBC prepare 兜底，分页 count 会复制原 BoundSql 标记。
        rewrite(statement.mappedStatement(), statement.boundSql());
    }

    private void rewrite(MappedStatement ms, BoundSql boundSql) {
        if (boundSql.hasAdditionalParameter(APPLIED_KEY) && boundSql.getAdditionalParameter(APPLIED_KEY) == APPLIED) return;
        List<DataScopeTable> controlled = tables.entrySet().stream()
            .filter(entry -> references.get(entry.getKey()).matcher(boundSql.getSql()).find())
            .map(Map.Entry::getValue).toList();
        if (controlled.isEmpty()) return; // 未注册的公共/管理表不套用业务所有者模型。
        if (controlled.size() != 1) throw DataScopeSqlRewriter.denied("受控 SQL 只能涉及一个业务表");
        var tenant = TenantContextHolder.require();
        if (tenant.platformWide()) throw DataScopeSqlRewriter.denied("受控数据不允许平台全租户视图，请先代入目标租户");
        String permission = operations.computeIfAbsent(ms.getId(), this::operation);
        DataScopePolicy policy = provider.currentPolicy(permission);
        if (policy == null || !policy.permission().equals(permission)
            || !policy.tenantId().equals(tenant.tenantId())
            || !policy.sessionVersion().equals(tenant.sessionVersion())) {
            throw DataScopeSqlRewriter.denied("数据权限策略缺失或主体、租户、版本不匹配");
        }
        Statement parsed;
        try {
            parsed = CCJSqlParserUtil.parse(boundSql.getSql());
        } catch (Exception ex) {
            throw DataScopeSqlRewriter.denied("无法安全解析受控 SQL");
        }
        PluginUtils.mpBoundSql(boundSql).sql(rewriter.rewrite(parsed, controlled.get(0), policy));
        boundSql.setAdditionalParameter(APPLIED_KEY, APPLIED);
    }

    private String operation(String statementId) {
        int split = statementId.lastIndexOf('.');
        try {
            Class<?> mapper = Class.forName(statementId.substring(0, split));
            String methodName = statementId.substring(split + 1);
            var matches = java.util.Arrays.stream(mapper.getMethods())
                .filter(method -> method.getName().equals(methodName)).toList();
            if (matches.size() != 1) throw DataScopeSqlRewriter.denied("受控 Mapper 操作不能缺失或重载");
            DataScope scope = matches.get(0).getAnnotation(DataScope.class);
            if (scope == null || !scope.value().matches("[a-zA-Z0-9_.:-]{1,128}")) {
                throw DataScopeSqlRewriter.denied("受控 Mapper 缺少有效 DataScope 操作声明");
            }
            return scope.value();
        } catch (ClassNotFoundException | IndexOutOfBoundsException ex) {
            throw DataScopeSqlRewriter.denied("无法解析受控 Mapper 操作");
        }
    }
}
