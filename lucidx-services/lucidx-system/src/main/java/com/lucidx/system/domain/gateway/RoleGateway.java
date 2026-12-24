package com.lucidx.system.domain.gateway;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.RoleResourceCleanup;
import org.jspecify.annotations.Nullable;

/**
 * 角色持久化端口。
 *
 * <p>普通 CRUD 由租户拦截器限定在当前租户；{@code lx_sys_role_resource} 没有租户列，
 * 因此授权读写须先验证角色归属，批量查询在同一条 SQL 中约束角色所属租户。</p>
 */
public interface RoleGateway {

	Optional<Role> findById(long roleId);

	Optional<Role> findByCode(String roleCode);

	boolean existsByCode(String roleCode);

	record PageItem(Role role, String tenantCode, String tenantName) {
	}

	PageResult<PageItem> pageWithTenant(@Nullable String keyword, @Nullable String status,
			int pageNum, int pageSize, @Nullable String orderBy, @Nullable String orderDirection);

	default PageResult<PageItem> pageWithTenant(@Nullable String keyword, @Nullable String status,
			int pageNum, int pageSize) {
		return pageWithTenant(keyword, status, pageNum, pageSize, null, null);
	}

	default PageResult<Role> page(@Nullable String keyword, @Nullable String status,
			int pageNum, int pageSize) {
		PageResult<PageItem> result = pageWithTenant(keyword, status, pageNum, pageSize);
		return PageResult.of(result.records().stream().map(PageItem::role).toList(),
			result.total(), result.pageNum(), result.pageSize());
	}

	void insert(Role role);

	void update(Role role);

	/**
	 * 物理删除角色（受保护角色由领域层拦截），并清理授权与用户角色关系
	 */
	void deleteById(long roleId);

	/**
	 * 已授权的资源主键（写时展开后的快照）
	 */
	Set<Long> findResourceIds(long roleId);

	/**
	 * 批量按主键取角色（当前租户内）
	 */
	List<Role> findByIds(Collection<Long> roleIds);

	/**
	 * 多个角色已授权资源的并集（权限快照用）
	 */
	Set<Long> findResourceIdsByRoleIds(Collection<Long> roleIds);

	/** 按可见角色分组，禁止把不同角色的字段权限和操作权限做笛卡尔组合。 */
	Map<Long, Set<Long>> grantsByRole(Collection<Long> roleIds);

	/**
	 * 覆盖式替换授权：调用方必须已确认角色属于当前租户
	 */
	void replaceResources(long roleId, Collection<Long> resourceIds);

	/**
	 * 统计指定租户下超出允许权限池的角色授权（只读，用于影响预览）。
	 *
	 * <p>跨租户查询：必须显式按 tenantId 限定并走 {@code @TenantIgnore}。</p>
	 */
	RoleResourceCleanup countResourcesOutsidePool(long tenantId, Collection<Long> allowedResourceIds);

	/**
	 * 清理指定租户下超出允许权限池的角色授权。
	 *
	 * <p>权限池回收/缩容后同步收敛角色授权；{@code allowedResourceIds} 为空时清理全部角色授权。</p>
	 */
	RoleResourceCleanup removeResourcesOutsidePool(long tenantId, Collection<Long> allowedResourceIds);
}
