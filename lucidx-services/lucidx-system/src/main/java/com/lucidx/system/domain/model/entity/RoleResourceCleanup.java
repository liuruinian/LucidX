package com.lucidx.system.domain.model.entity;

/**
 * 清理超出权限池的角色授权结果。
 *
 * @param deletedRows   被删除的 {@code lx_sys_role_resource} 行数
 * @param affectedRoles 涉及的角色数
 */
public record RoleResourceCleanup(long deletedRows, long affectedRoles) {

    public static RoleResourceCleanup none() {
        return new RoleResourceCleanup(0L, 0L);
    }

    public boolean changed() {
        return deletedRows > 0;
    }
}
