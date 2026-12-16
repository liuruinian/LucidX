package com.lucidx.system.domain.gateway;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.Role;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 角色持久化端口。
 *
 * <p>普通 CRUD 由租户拦截器限定在当前租户；{@code lx_sys_role_resource} 没有租户列，
 * 因此所有授权读写前都必须先用 {@code findById} 确认角色归属。</p>
 */
public interface RoleGateway {

    Optional<Role> findById(long roleId);

    Optional<Role> findByCode(String roleCode);

    boolean existsByCode(String roleCode);

    PageResult<Role> page(String keyword, String status, int pageNum, int pageSize);

    void insert(Role role);

    void update(Role role);

    /** 物理删除角色（受保护角色由领域层拦截），并清理授权与用户角色关系 */
    void deleteById(long roleId);

    /** 已授权的资源主键（写时展开后的快照） */
    Set<Long> findResourceIds(long roleId);

    /** 批量按主键取角色（当前租户内） */
    List<Role> findByIds(Collection<Long> roleIds);

    /** 多个角色已授权资源的并集（权限快照用） */
    Set<Long> findResourceIdsByRoleIds(Collection<Long> roleIds);

    /** 覆盖式替换授权：调用方必须已确认角色属于当前租户 */
    void replaceResources(long roleId, Collection<Long> resourceIds);
}
