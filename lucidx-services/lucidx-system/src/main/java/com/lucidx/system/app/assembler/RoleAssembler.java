package com.lucidx.system.app.assembler;

import com.lucidx.system.app.vo.RoleDiffVO;
import com.lucidx.system.app.vo.RoleVO;
import com.lucidx.system.domain.model.entity.Role;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 角色领域对象 → 视图对象。
 */
public final class RoleAssembler {

    private RoleAssembler() {
    }

    public static RoleVO toVO(Role role) {
        RoleVO vo = new RoleVO();
        vo.setId(role.getId());
        vo.setRoleCode(role.getRoleCode());
        vo.setRoleName(role.getRoleName());
        vo.setDataScope(role.getDataScope());
        vo.setProtectedRole(role.isProtectedRole());
        vo.setStatus(role.getStatus());
        return vo;
    }

    public static RoleDiffVO toDiff(Collection<Long> existing, Set<Long> target) {
        List<Long> added = target.stream().filter(id -> !existing.contains(id)).sorted().toList();
        List<Long> removed = existing.stream().filter(id -> !target.contains(id)).sorted().toList();
        RoleDiffVO diff = new RoleDiffVO();
        diff.setAdded(added);
        diff.setRemoved(removed);
        diff.setTotal(target.size());
        return diff;
    }
}
