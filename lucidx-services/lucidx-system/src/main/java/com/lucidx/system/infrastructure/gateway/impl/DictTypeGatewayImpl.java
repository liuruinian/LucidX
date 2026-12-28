package com.lucidx.system.infrastructure.gateway.impl;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictType;
import com.lucidx.system.infrastructure.dataobject.DictTypeDO;
import com.lucidx.system.infrastructure.mapper.DictTypeMapper;
import org.jspecify.annotations.Nullable;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

/**
 * 字典类型持久化适配器。全局表，无租户列。
 */
@Component
public class DictTypeGatewayImpl implements DictTypeGateway {

	private final DictTypeMapper dictTypeMapper;

	public DictTypeGatewayImpl(DictTypeMapper dictTypeMapper) {
		this.dictTypeMapper = dictTypeMapper;
	}

	@Override
	public Optional<DictType> findById(long id) {
		return Optional.ofNullable(this.dictTypeMapper.selectById(id)).map(DictTypeConverter::toDomain);
	}

	@Override
	public Optional<DictType> findByCode(String typeCode) {
		if (typeCode == null || typeCode.isBlank()) {
			return Optional.empty();
		}
		return Optional.ofNullable(this.dictTypeMapper.selectOne(Wrappers.<DictTypeDO>lambdaQuery()
			.eq(DictTypeDO::getTypeCode, typeCode)
			.last("limit 1"))).map(DictTypeConverter::toDomain);
	}

	/**
	 * 使用排他行锁读取类型，锁持续到事务提交。
	 *
	 * <p>修订令牌校验和删除前置数量检查都必须在该锁保护下执行。</p>
	 */
	@Override
	public Optional<DictType> findForUpdate(long id) {
		return Optional.ofNullable(this.dictTypeMapper.selectOne(Wrappers.<DictTypeDO>lambdaQuery()
			.eq(DictTypeDO::getId, id).last("FOR UPDATE"))).map(DictTypeConverter::toDomain);
	}

	/**
	 * 使用共享行锁读取类型，与类型修改或删除的排他锁互斥。
	 */
	@Override
	public List<DictType> lockForItems(Set<String> codes) {
		if (codes.isEmpty()) {
			return List.of();
		}
		return this.dictTypeMapper.selectList(Wrappers.<DictTypeDO>lambdaQuery()
			.in(DictTypeDO::getTypeCode, codes).orderByAsc(DictTypeDO::getId).last("FOR SHARE"))
			.stream().map(DictTypeConverter::toDomain).toList();
	}

	@Override
	public boolean existsByCode(String typeCode) {
		return this.dictTypeMapper.exists(Wrappers.<DictTypeDO>lambdaQuery()
			.eq(DictTypeDO::getTypeCode, typeCode));
	}

	@Override
	public List<DictType> list(String keyword, String status) {
		String pattern = pattern(keyword);
		return this.dictTypeMapper.selectList(Wrappers.<DictTypeDO>lambdaQuery()
				.and(pattern != null, wrapper -> wrapper
					.apply("lower(type_code) like lower({0})", pattern)
					.or()
					.apply("lower(type_name) like lower({0})", pattern))
				.eq(status != null && !status.isBlank(), DictTypeDO::getStatus, status)
				.orderByAsc(DictTypeDO::getTypeCode)).stream()
			.map(DictTypeConverter::toDomain)
			.toList();
	}

	@Override
	public void insert(DictType dictType) {
		try {
			this.dictTypeMapper.insert(DictTypeConverter.toDataObject(dictType));
		}
		catch (DuplicateKeyException failure) {
			throw new ServiceException(ErrorCode.CONFLICT, "字典类型编码已存在: " + dictType.getTypeCode(), failure);
		}
	}

	/**
	 * 显式更新名称、说明和状态，避免编码或系统内置标记被覆盖。
	 */
	@Override
	public void update(DictType dictType) {
		DictTypeDO patch = new DictTypeDO();
		int rows = this.dictTypeMapper.update(patch, Wrappers.<DictTypeDO>lambdaUpdate()
			.eq(DictTypeDO::getId, dictType.getId())
			.set(DictTypeDO::getTypeName, dictType.getTypeName())
			.set(DictTypeDO::getDescription, dictType.getDescription())
			.set(DictTypeDO::getStatus, dictType.getStatus()));
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在或已删除: " + dictType.getId());
		}
	}

	@Override
	public void deleteById(long id) {
		int rows = this.dictTypeMapper.deleteById(id);
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在或已删除: " + id);
		}
	}

	static @Nullable String pattern(@Nullable String keyword) {
		return keyword == null || keyword.isBlank() ? null
				: "%" + keyword.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
	}
}
