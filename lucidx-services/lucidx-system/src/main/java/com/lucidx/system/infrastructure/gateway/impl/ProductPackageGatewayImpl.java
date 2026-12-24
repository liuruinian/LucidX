package com.lucidx.system.infrastructure.gateway.impl;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.event.PolicyChanged;
import com.lucidx.system.domain.gateway.ProductPackageGateway;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.model.entity.ProductPackage;
import com.lucidx.system.infrastructure.dataobject.ProductPackageDO;
import com.lucidx.system.infrastructure.mapper.ProductPackageMapper;
import com.lucidx.system.infrastructure.mapper.ProductPackagePoolMapper;
import com.lucidx.system.infrastructure.mapper.ProductPackageResourceMapper;
import org.jspecify.annotations.Nullable;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 产品包持久化适配器。
 */
@Component
public class ProductPackageGatewayImpl implements ProductPackageGateway {

	private final ProductPackageMapper productPackageMapper;
	private final ProductPackageResourceMapper packageResourceMapper;
	private final ProductPackagePoolMapper pools;
	private final ApplicationEventPublisher events;
	private final ResourceGateway resources;

	public ProductPackageGatewayImpl(ProductPackageMapper productPackageMapper,
			ProductPackageResourceMapper packageResourceMapper, ProductPackagePoolMapper pools,
			ApplicationEventPublisher events, ResourceGateway resources) {
		this.productPackageMapper = productPackageMapper;
		this.packageResourceMapper = packageResourceMapper;
		this.pools = pools;
		this.events = events;
		this.resources = resources;
	}

	@Override
	public PageResult<ProductPackage> page(@Nullable String keyword, @Nullable String binding, int pageNum,
			int pageSize, @Nullable String orderBy, @Nullable String orderDirection) {
		String pattern = pattern(keyword);
		String subscribed = "select 1 from lx_sys_tenant t where t.package_id = lx_sys_product_package.id";
		LambdaQueryWrapper<ProductPackageDO> wrapper = Wrappers.<ProductPackageDO>lambdaQuery()
				.and(pattern != null, query -> query
					.apply("lower(package_code) like lower({0})", pattern)
					.or()
					.apply("lower(package_name) like lower({0})", pattern))
				.exists("BOUND".equals(binding), subscribed)
				.notExists("UNBOUND".equals(binding), subscribed)
				;
		applyOrder(wrapper, orderBy, orderDirection);
		Page<ProductPackageDO> page = this.productPackageMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
		List<ProductPackage> records = page.getRecords().stream().map(ProductPackageConverter::toDomain).toList();
		return PageResult.of(records, page.getTotal(), pageNum, pageSize);
	}

	private void applyOrder(LambdaQueryWrapper<ProductPackageDO> wrapper, @Nullable String orderBy,
			@Nullable String orderDirection) {
		String field = orderBy == null ? "" : orderBy.trim().toLowerCase(Locale.ROOT);
		boolean desc = "DESC".equalsIgnoreCase(orderDirection);
		switch (field) {
			case "package_code" -> order(wrapper, desc, ProductPackageDO::getPackageCode);
			case "package_name" -> order(wrapper, desc, ProductPackageDO::getPackageName);
			case "remark" -> order(wrapper, desc, ProductPackageDO::getRemark);
			case "created_at" -> order(wrapper, desc, ProductPackageDO::getCreatedAt);
			case "updated_at" -> order(wrapper, desc, ProductPackageDO::getUpdatedAt);
			default -> wrapper.orderByDesc(ProductPackageDO::getCreatedAt);
		}
		wrapper.orderByDesc(ProductPackageDO::getId);
	}

	private void order(LambdaQueryWrapper<ProductPackageDO> wrapper, boolean desc,
			com.baomidou.mybatisplus.core.toolkit.support.SFunction<ProductPackageDO, ?> column) {
		if (desc) {
			wrapper.orderByDesc(column);
		}
		else {
			wrapper.orderByAsc(column);
		}
	}

	@Override
	public List<ResourceLink> links(List<Long> packageIds) {
		return packageIds.isEmpty() ? List.of()
				: List.copyOf(this.packageResourceMapper.links(List.copyOf(packageIds)));
	}

	@Override
	public List<BindingCount> counts(List<Long> packageIds) {
		return packageIds.isEmpty() ? List.of()
				: List.copyOf(this.productPackageMapper.counts(List.copyOf(packageIds)));
	}

	@Override
	public PageResult<Subscriber> subscribers(long packageId, @Nullable String keyword, int pageNum, int pageSize) {
		Page<Subscriber> page = new Page<>(pageNum, pageSize);
		List<Subscriber> rows = this.productPackageMapper.subscribers(page, packageId, pattern(keyword));
		return PageResult.of(rows, page.getTotal(), pageNum, pageSize);
	}

	@Override
	public List<Long> subscriberBatch(long packageId, long afterId, int size, boolean lock) {
		return List.copyOf(this.productPackageMapper.subscriberBatch(packageId, afterId, size, lock));
	}

	@Override
	public List<Impact> impacts(long packageId, List<Long> tenantIds, Set<Long> target) {
		return List.copyOf(this.pools.impacts(packageId, List.copyOf(tenantIds), Set.copyOf(target)));
	}

	@Override
	@Transactional
	public void synchronize(long packageId, List<Impact> impacts) {
		List<Long> ids = impacts.stream().map(Impact::tenantId).toList();
		if (ids.isEmpty()) {
			return;
		}
		this.pools.removePackageRows(packageId, ids);
		this.pools.addPackageRows(packageId, ids);
		long expected = impacts.stream().mapToLong(Impact::grants).sum();
		if (expected > 0 && this.pools.revokeOutsidePool(packageId, ids) != expected) {
			throw new ServiceException(ErrorCode.CONFLICT, "租户角色授权已变化，请重新预览");
		}
		List<Long> invalidated = impacts.stream().filter(Impact::invalidatesSession).map(Impact::tenantId).toList();
		if (invalidated.isEmpty()) {
			return;
		}
		if (this.pools.bumpSessions(packageId, invalidated) != invalidated.size()) {
			throw new ServiceException(ErrorCode.CONFLICT, "租户绑定已变化，请重新预览");
		}
		invalidated.forEach(id -> this.events.publishEvent(new PolicyChanged(id)));
	}

	private static @Nullable String pattern(@Nullable String keyword) {
		return keyword == null || keyword.isBlank() ? null
				: "%" + keyword.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
	}

	@Override
	public Optional<ProductPackage> findById(long packageId) {
		return Optional.ofNullable(this.productPackageMapper.selectById(packageId))
			.map(ProductPackageConverter::toDomain);
	}

	@Override
	public Optional<ProductPackage> findForBinding(long packageId) {
		return Optional.ofNullable(this.productPackageMapper.selectOne(Wrappers.<ProductPackageDO>lambdaQuery()
			.eq(ProductPackageDO::getId, packageId).last("FOR SHARE"))).map(ProductPackageConverter::toDomain);
	}

	@Override
	public Optional<ProductPackage> findForUpdate(long packageId) {
		return Optional.ofNullable(this.productPackageMapper.selectOne(Wrappers.<ProductPackageDO>lambdaQuery()
			.eq(ProductPackageDO::getId, packageId).last("FOR UPDATE"))).map(ProductPackageConverter::toDomain);
	}

	@Override
	public List<ProductPackage> findByIds(Collection<Long> packageIds) {
		if (packageIds == null || packageIds.isEmpty()) {
			return List.of();
		}
		return this.productPackageMapper.selectList(Wrappers.<ProductPackageDO>lambdaQuery()
				.in(ProductPackageDO::getId, packageIds))
			.stream()
			.map(ProductPackageConverter::toDomain)
			.toList();
	}

	@Override
	public List<ProductPackage> listAll() {
		return this.productPackageMapper.selectList(Wrappers.<ProductPackageDO>lambdaQuery()
				.orderByAsc(ProductPackageDO::getPackageName)
				.orderByAsc(ProductPackageDO::getId))
			.stream()
			.map(ProductPackageConverter::toDomain)
			.toList();
	}

	@Override
	public boolean existsByCode(String packageCode, Long excludeId) {
		return this.productPackageMapper.exists(Wrappers.<ProductPackageDO>lambdaQuery()
			.eq(ProductPackageDO::getPackageCode, packageCode)
			.ne(excludeId != null, ProductPackageDO::getId, excludeId));
	}

	@Override
	public boolean existsByName(String packageName, Long excludeId) {
		return this.productPackageMapper.exists(Wrappers.<ProductPackageDO>lambdaQuery()
			.eq(ProductPackageDO::getPackageName, packageName)
			.ne(excludeId != null, ProductPackageDO::getId, excludeId));
	}

	@Override
	public void insert(ProductPackage productPackage) {
		try {
			this.productPackageMapper.insert(ProductPackageConverter.toDataObject(productPackage));
		}
		catch (DuplicateKeyException failure) {
			throw new ServiceException(ErrorCode.CONFLICT, "产品包编码或名称已存在: " + productPackage.getPackageCode(), failure);
		}
	}

	@Override
	public void update(ProductPackage productPackage) {
		ProductPackageDO patch = new ProductPackageDO();
		int rows;
		try {
			rows = this.productPackageMapper.update(patch, Wrappers.<ProductPackageDO>lambdaUpdate()
				.eq(ProductPackageDO::getId, productPackage.getId())
				.set(ProductPackageDO::getPackageName, productPackage.getPackageName())
				.set(ProductPackageDO::getRemark, productPackage.getRemark()));
		}
		catch (DuplicateKeyException failure) {
			throw new ServiceException(ErrorCode.CONFLICT, "产品包名称已存在", failure);
		}
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "产品包不存在或已删除: " + productPackage.getId());
		}
	}

	@Override
	@Transactional
	public void deleteById(long packageId) {
		int rows = this.productPackageMapper.deleteById(packageId);
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "产品包不存在或已删除: " + packageId);
		}
		this.packageResourceMapper.deleteByPackageId(packageId);
	}

	@Override
	public Set<Long> findResourceIds(long packageId) {
		return new LinkedHashSet<>(this.packageResourceMapper.selectResourceIds(packageId));
	}

	@Override
	@Transactional
	public void replaceResources(long packageId, Collection<Long> resourceIds) {
		this.resources.lockByIds(resourceIds);
		this.packageResourceMapper.deleteByPackageId(packageId);
		if (resourceIds == null || resourceIds.isEmpty()) {
			return;
		}
		this.packageResourceMapper.insertBatch(packageId, new LinkedHashSet<>(resourceIds));
	}
}
