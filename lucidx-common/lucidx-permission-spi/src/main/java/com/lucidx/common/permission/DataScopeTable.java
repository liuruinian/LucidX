package com.lucidx.common.permission;

/**
 * 受控表由业务服务注册。仅接受简单标识符，所有者字段保持稳定。
 */
public record DataScopeTable(String table, String tenantColumn, String userColumn, String departmentColumn,
                             String organizationColumn) {
    public DataScopeTable {
        identifier(table);
        identifier(tenantColumn);
        identifier(userColumn);
        identifier(departmentColumn);
        identifier(organizationColumn);
        if (SetSize.unique(tenantColumn, userColumn, departmentColumn, organizationColumn) != 4) {
            throw new IllegalArgumentException("归属列不得重复");
        }
    }

    public static DataScopeTable standard(String table) {
        return new DataScopeTable(table, "tenant_id", "owner_user_id", "owner_dept_id", "owner_org_id");
    }

    private static void identifier(String value) {
        if (value == null || !value.matches("[a-z][a-z0-9_]{0,62}")) throw new IllegalArgumentException("归属标识符无效");
    }

    private static final class SetSize {
        private static int unique(String... values) {
            return new java.util.HashSet<>(java.util.List.of(values)).size();
        }
    }
}
