package com.lucidx.system.domain.gateway;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.ProductPackage;
import org.jspecify.annotations.Nullable;

/**
 * 产品包持久化端口。
 *
 * <p>产品包与套餐资源关系表均为全局表（已在 {@code lucidx.tenant.ignore-tables} 中），
 * 不按租户过滤；租户绑定与权限池同步由应用层显式校验。</p>
 */
public interface ProductPackageGateway {

	record ResourceLink(Long packageId, Long resourceId, @Nullable String resourceType) {
	}

	record BindingCount(Long packageId, Long total) {
	}

	record Subscriber(Long tenantId, String tenantCode, String tenantName, String status) {
	}

	record Impact(Long tenantId, Long sessionVersion, Long grants, Long roles, boolean poolChanged) {
		public boolean invalidatesSession() {
			return this.poolChanged || this.grants > 0;
		}
	}

	PageResult<ProductPackage> page(@Nullable String keyword, @Nullable String binding, int pageNum,
			int pageSize, @Nullable String orderBy, @Nullable String orderDirection);

	default PageResult<ProductPackage> page(@Nullable String keyword, @Nullable String binding, int pageNum,
			int pageSize) {
		return page(keyword, binding, pageNum, pageSize, null, null);
	}

	List<ResourceLink> links(List<Long> packageIds);

	List<BindingCount> counts(List<Long> packageIds);

	PageResult<Subscriber> subscribers(long packageId, @Nullable String keyword, int pageNum, int pageSize);

	List<Long> subscriberBatch(long packageId, long afterId, int size, boolean lock);

	List<Impact> impacts(long packageId, List<Long> tenantIds, Set<Long> target);

	void synchronize(long packageId, List<Impact> impacts);

	Optional<ProductPackage> findById(long packageId);

	/** 绑定时持有共享锁，产品包的修改和删除持有排他锁。 */
	Optional<ProductPackage> findForBinding(long packageId);

	Optional<ProductPackage> findForUpdate(long packageId);

	List<ProductPackage> findByIds(Collection<Long> packageIds);

	List<ProductPackage> listAll();

	/**
	 * 编码唯一校验；excludeId 非空时排除自身（更新场景）
	 */
	boolean existsByCode(String packageCode, Long excludeId);

	/**
	 * 名称唯一校验；excludeId 非空时排除自身（更新场景）
	 */
	boolean existsByName(String packageName, Long excludeId);

	void insert(ProductPackage productPackage);

	void update(ProductPackage productPackage);

	/**
	 * 物理删除产品包及其资源闭包
	 */
	void deleteById(long packageId);

	/**
	 * 展开后的完整资源闭包
	 */
	Set<Long> findResourceIds(long packageId);

	/**
	 * 覆盖式替换套餐资源闭包
	 */
	void replaceResources(long packageId, Collection<Long> resourceIds);
}
