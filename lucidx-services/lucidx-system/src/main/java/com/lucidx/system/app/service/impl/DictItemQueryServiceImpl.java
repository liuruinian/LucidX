package com.lucidx.system.app.service.impl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.assembler.DictItemAssembler;
import com.lucidx.system.app.dto.DictPageQuery;
import com.lucidx.system.app.service.DictItemQueryService;
import com.lucidx.system.app.vo.DictItemVO;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictItem;
import com.lucidx.system.domain.model.entity.DictType;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字典项读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class DictItemQueryServiceImpl implements DictItemQueryService {

	private final DictItemGateway dictItemGateway;
	private final DictTypeGateway dictTypeGateway;

	public DictItemQueryServiceImpl(DictItemGateway dictItemGateway, DictTypeGateway dictTypeGateway) {
		this.dictItemGateway = dictItemGateway;
		this.dictTypeGateway = dictTypeGateway;
	}

	@Override
	public PageResult<DictItemVO> page(DictPageQuery query) {
		PageResult<DictItem> result = this.dictItemGateway.page(query.getTypeCode(), query.getKeyword(),
			query.getStatus(), query.getPageNum(), query.getPageSize(),
			query.getOrderBy(), query.getOrderDirection());
		Map<String, Boolean> systemFlags = systemFlags(query.getTypeCode());
		List<DictItemVO> records = result.records().stream()
			.map(item -> DictItemAssembler.toVO(item, systemFlags.getOrDefault(item.getTypeCode(), false)))
			.toList();
		return PageResult.of(records, result.total(), result.pageNum(), result.pageSize());
	}

	@Override
	public DictItemVO detail(long id) {
		DictItem dictItem = this.dictItemGateway.findById(id)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "字典项不存在: " + id));
		DictType type = requireType(dictItem.getTypeCode());
		return DictItemAssembler.toVO(dictItem, type.isSystemFlag());
	}

	@Override
	public List<DictItemVO> items(String typeCode) {
		DictType type = requireType(typeCode);
		if (!type.active()) {
			return List.of();
		}
		return this.dictItemGateway.listActiveByType(typeCode).stream()
			.map(item -> DictItemAssembler.toVO(item, type.isSystemFlag()))
			.toList();
	}

	@Override
	@Transactional // 导出需要在同一事务写审计 outbox，覆盖类级只读声明。
	@com.lucidx.common.audit.Audited(operation = "system:dict:export", targetType = "DICT_EXPORT", targetIndex = -1)
	public List<DictItemVO> listForExport(String typeCode, String keyword, String status) {
		DictPageQuery query = new DictPageQuery();
		query.setTypeCode(typeCode);
		query.setKeyword(keyword);
		query.setStatus(status);
		return export(query, null);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:dict:export", targetType = "DICT_EXPORT", targetIndex = -1)
	public List<DictItemVO> listForExport(DictPageQuery query, @Nullable List<Long> ids) {
		return export(query, ids);
	}

	private List<DictItemVO> export(DictPageQuery query, @Nullable List<Long> ids) {
		String typeCode = query.getTypeCode();
		if (ids != null && (typeCode == null || typeCode.isBlank() || ids.isEmpty() || ids.size() > 500
				|| ids.stream().anyMatch(id -> id == null || id <= 0)
				|| ids.stream().distinct().count() != ids.size())) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "请指定类型并选择 1 至 500 个不同字典项");
		}
		Map<String, Boolean> systemFlags = systemFlags(typeCode);
		List<DictItem> items = this.dictItemGateway.exportRows(typeCode, query.getKeyword(), query.getStatus(),
			ids == null ? List.of() : List.copyOf(ids), query.getOrderBy(), query.getOrderDirection());
		if (ids != null && items.size() != ids.size()) {
			throw new ServiceException(ErrorCode.CONFLICT, "所选字典项已变化或超出范围，请重新查询");
		}
		return items.stream()
			.map(item -> DictItemAssembler.toVO(item, systemFlags.getOrDefault(item.getTypeCode(), false)))
			.toList();
	}

	private DictType requireType(String typeCode) {
		return this.dictTypeGateway.findByCode(typeCode)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在: " + typeCode));
	}

	private Map<String, Boolean> systemFlags(@Nullable String typeCode) {
		if (typeCode != null && !typeCode.isBlank()) {
			return Map.of(typeCode, requireType(typeCode).isSystemFlag());
		}
		Map<String, Boolean> result = new HashMap<>();
		for (DictType type : this.dictTypeGateway.list(null, null)) {
			result.put(type.getTypeCode(), type.isSystemFlag());
		}
		return result;
	}
}
