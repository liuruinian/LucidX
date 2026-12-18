package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;

import java.util.Objects;
import java.util.Set;

/**
 * 角色聚合根。
 *
 * <p>身份字段（{@code roleCode}）与资料字段分开处理：受保护角色（如租户管理员）连改名都要谨慎，
 * 更不允许改编码——编码会被写进 JWT 的 {@code roles} claim，改了等于历史令牌里的角色对不上号。</p>
 */
public class Role {

    /**
     * 数据范围取值（v0.1 只落到字段，v0.3 由数据权限引擎消费）
     */
    public static final Set<String> DATA_SCOPES = Set.of("ALL", "SELF", "DEPT", "DEPT_TREE", "CUSTOM");

    private final Long id;
    private final String roleCode;
    private final String roleName;
    private final String dataScope;
    private final boolean protectedRole;
    private final String status;

    private Role(Long id, String roleCode, String roleName, String dataScope, boolean protectedRole,
                 String status) {
        this.id = id;
        this.roleCode = roleCode;
        this.roleName = roleName;
        this.dataScope = dataScope;
        this.protectedRole = protectedRole;
        this.status = status;
    }

    public static Role create(Long id, String roleCode, String roleName, String dataScope) {
        validateCode(roleCode);
        validateName(roleName);
        return new Role(id, roleCode, roleName, normalizeScope(dataScope), false, LxConstants.STATUS_ACTIVE);
    }

    /**
     * 从持久化层重建：不做业务校验
     */
    public static Role restore(Long id, String roleCode, String roleName, String dataScope,
                               boolean protectedRole, String status) {
        return new Role(id, roleCode, roleName, dataScope, protectedRole, status);
    }

    private static void validateCode(String roleCode) {
        if (roleCode == null || !roleCode.matches("^[A-Z][A-Z0-9_]{2,63}$")) {
            throw new ServiceException(ErrorCode.PARAM_INVALID,
                "角色编码必须是大写字母开头、仅含大写字母/数字/下划线，长度 3~64");
        }
    }

    private static void validateName(String roleName) {
        if (roleName == null || roleName.isBlank() || roleName.length() > 64) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "角色名称不能为空且不超过 64 字符");
        }
    }

    private static String normalizeScope(String dataScope) {
        String upper = dataScope == null || dataScope.isBlank() ? "SELF" : dataScope.trim().toUpperCase();
        if (!DATA_SCOPES.contains(upper)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "数据范围只能是 " + DATA_SCOPES);
        }
        return upper;
    }

    /**
     * 改资料：编码不可变，数据范围可调
     */
    public Role updateProfile(String newName, String newDataScope) {
        validateName(newName);
        return new Role(id, roleCode, newName, normalizeScope(newDataScope), protectedRole, status);
    }

    public Role changeStatus(String targetStatus) {
        String target = targetStatus == null ? "" : targetStatus.trim().toUpperCase();
        if (!LxConstants.STATUS_ACTIVE.equals(target) && !LxConstants.STATUS_DISABLED.equals(target)) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "状态只能是 ACTIVE 或 DISABLED");
        }
        return new Role(id, roleCode, roleName, dataScope, protectedRole, target);
    }

    public void checkDeletable() {
        if (protectedRole) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "受保护角色不允许删除: " + roleCode);
        }
    }

    public boolean active() {
        return LxConstants.STATUS_ACTIVE.equals(status);
    }

    public Long getId() {
        return id;
    }

    public String getRoleCode() {
        return roleCode;
    }

    public String getRoleName() {
        return roleName;
    }

    public String getDataScope() {
        return dataScope;
    }

    public boolean isProtectedRole() {
        return protectedRole;
    }

    public String getStatus() {
        return status;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Role role && Objects.equals(id, role.id);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(id);
    }
}

