package com.lucidx.system.domain.gateway;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.lucidx.system.domain.model.entity.Resource;
import com.lucidx.system.domain.model.entity.ResourceRef;

/**
 * 资源树持久化端口。
 *
 * <p>资源树是全局表（已在忽略清单中），不按租户过滤；
 * 租户可见范围由权限池与 {@code scope} 在应用层叠加。</p>
 */
public interface ResourceGateway {

	/**
	 * 展开用最小投影：只含父子关系与类型
	 */
	List<ResourceRef> findAll();

	/**
	 * 完整节点列表（树与导航用）
	 */
	List<Resource> findAllNodes();

	Optional<Resource> findById(long resourceId);

	Optional<Resource> findByIdForUpdate(long resourceId);

	void lockByIds(Collection<Long> ids);

	boolean existsByCode(String resourceCode);

	void insert(Resource resource);

	void update(Resource resource, long expectedRevision);

	/**
	 * 物理删除叶子节点，并清掉它在角色/权限池里的引用（由网关实现负责）
	 */
	void deleteById(long resourceId, long expectedRevision);

	long countChildren(long resourceId);

	long countRoleReferences(long resourceId);

	long countPackageReferences(long resourceId);

	List<Long> findByIds(Collection<Long> ids);
}
