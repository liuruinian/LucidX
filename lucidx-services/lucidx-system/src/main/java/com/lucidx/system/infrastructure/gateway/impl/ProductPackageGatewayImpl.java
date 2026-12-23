package com.lucidx.system.infrastructure.gateway.impl;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.ProductPackageGateway;
import com.lucidx.system.domain.model.entity.ProductPackage;
import com.lucidx.system.infrastructure.dataobject.ProductPackageDO;
import com.lucidx.system.infrastructure.mapper.ProductPackageMapper;
import com.lucidx.system.infrastructure.mapper.ProductPackageResourceMapper;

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

	public ProductPackageGatewayImpl(ProductPackageMapper productPackageMapper,
			ProductPackageResourceMapper packageResourceMapper) {
		this.productPackageMapper = productPackageMapper;
		this.packageResourceMapper = packageResourceMapper;
	}

	@Override
	public PageResult<ProductPackage> page(String keyword, int pageNum, int pageSize) {
		Page<ProductPackageDO> page = this.productPackageMapper.selectPage(new Page<>(pageNum, pageSize),
			Wrappers.<ProductPackageDO>lambdaQuery()
				.and(keyword != null && !keyword.isBlank(), wrapper -> wrapper
					.apply("lower(package_code) like lower({0})", "%" + keyword + "%")
					.or()
					.apply("lower(package_name) like lower({0})", "%" + keyword + "%"))
				.orderByDesc(ProductPackageDO::getCreatedAt)
				.orderByDesc(ProductPackageDO::getId));
		List<ProductPackage> records = page.getRecords().stream().map(ProductPackageConverter::toDomain).toList();
		return PageResult.of(records, page.getTotal(), pageNum, pageSize);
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
		int rows = this.productPackageMapper.update(patch, Wrappers.<ProductPackageDO>lambdaUpdate()
			.eq(ProductPackageDO::getId, productPackage.getId())
			.set(ProductPackageDO::getPackageName, productPackage.getPackageName())
			.set(ProductPackageDO::getRemark, productPackage.getRemark()));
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
		this.packageResourceMapper.deleteByPackageId(packageId);
		if (resourceIds == null || resourceIds.isEmpty()) {
			return;
		}
		this.packageResourceMapper.insertBatch(packageId, new LinkedHashSet<>(resourceIds));
	}
}
