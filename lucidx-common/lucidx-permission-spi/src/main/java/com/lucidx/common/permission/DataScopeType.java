package com.lucidx.common.permission;

/**
 * ALL 仅代表当前租户、当前操作；兼职部门不自动加入 DEPT 或 DEPT_TREE。
 */
public enum DataScopeType {
    ALL, SELF, DEPT, DEPT_TREE, CUSTOM
}
