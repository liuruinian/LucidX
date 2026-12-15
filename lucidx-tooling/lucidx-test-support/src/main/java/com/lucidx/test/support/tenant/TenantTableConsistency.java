package com.lucidx.test.support.tenant;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 租户表与 {@code ignore-tables} 的一致性自检。
 *
 * <p>要守住的两条（设计 2.8）：</p>
 * <ol>
 *   <li>含 {@code tenant_id} 的表 → 绝不能进 {@code ignore-tables}，否则该表完全失去租户隔离。</li>
 *   <li>不含 {@code tenant_id} 的表 → 必须进 {@code ignore-tables}，否则拦截器会拼出
 *       {@code column tenant_id does not exist}，而这类错误只在跑该表时才暴露。</li>
 * </ol>
 *
 * <p>放在测试期而不是运行时：它依赖库的当前结构，启动时跑会把"迁移尚未执行"当成故障。</p>
 */
public final class TenantTableConsistency {

    /** 框架自身/迁移工具的表，天然不参与业务租户判定 */
    private static final Set<String> TECHNICAL_TABLES = Set.of("flyway_schema_history", "databasechangelog", "databasechangeloglock");

    private TenantTableConsistency() {
    }

    /**
     * 返回问题清单，空表示一致。
     *
     * @param ignoreTables 配置里的 {@code lucidx.tenant.ignore-tables}
     * @param extraTenantless 额外允许的无租户表（如对接方的只读表）
     */
    public static List<String> problems(JdbcTemplate jdbcTemplate,
                                        Collection<String> ignoreTables,
                                        Collection<String> extraTenantless) {
        Set<String> businessTables = queryTables(jdbcTemplate);
        Set<String> tenantTables = queryTenantTables(jdbcTemplate);
        Set<String> ignored = normalize(ignoreTables);
        Set<String> allowedTenantless = normalize(extraTenantless);

        List<String> problems = new ArrayList<>();
        tenantTables.stream()
                .filter(ignored::contains)
                .sorted()
                .forEach(table -> problems.add("含 tenant_id 却被列入 ignore-tables（隔离将失效）: " + table));

        businessTables.stream()
                .filter(table -> !tenantTables.contains(table))
                .filter(table -> !ignored.contains(table))
                .filter(table -> !allowedTenantless.contains(table))
                .sorted()
                .forEach(table -> problems.add("不含 tenant_id 且未列入 ignore-tables（SQL 会报列不存在）: " + table));
        return problems;
    }

    /**
     * 断言一致；不一致直接抛 {@link AssertionError} 并列出全部问题。
     */
    public static void assertConsistent(JdbcTemplate jdbcTemplate,
                                        Collection<String> ignoreTables,
                                        Collection<String> extraTenantless) {
        List<String> problems = problems(jdbcTemplate, ignoreTables, extraTenantless);
        if (!problems.isEmpty()) {
            throw new AssertionError("租户表与 ignore-tables 不一致：" + System.lineSeparator()
                    + String.join(System.lineSeparator(), problems));
        }
    }

    static Set<String> queryTables(JdbcTemplate jdbcTemplate) {
        List<String> tables = jdbcTemplate.queryForList(
                "select table_name from information_schema.tables "
                        + "where table_schema = current_schema() and table_type = 'BASE TABLE'",
                String.class);
        Set<String> result = new LinkedHashSet<>();
        tables.stream().map(TenantTableConsistency::normalize).filter(name -> !TECHNICAL_TABLES.contains(name))
                .forEach(result::add);
        return result;
    }

    static Set<String> queryTenantTables(JdbcTemplate jdbcTemplate) {
        List<String> tables = jdbcTemplate.queryForList(
                "select table_name from information_schema.columns "
                        + "where table_schema = current_schema() and column_name = 'tenant_id'",
                String.class);
        Set<String> result = new LinkedHashSet<>();
        tables.stream().map(TenantTableConsistency::normalize).forEach(result::add);
        return result;
    }

    private static Set<String> normalize(Collection<String> tableNames) {
        Set<String> result = new LinkedHashSet<>();
        if (tableNames == null) {
            return result;
        }
        tableNames.stream()
                .filter(name -> name != null && !name.isBlank())
                .map(TenantTableConsistency::normalize)
                .forEach(result::add);
        return result;
    }

    private static String normalize(String tableName) {
        String normalized = tableName.trim().replace("\"", "").replace("`", "").toLowerCase(Locale.ROOT);
        int dot = normalized.lastIndexOf('.');
        return dot >= 0 ? normalized.substring(dot + 1) : normalized;
    }
}
