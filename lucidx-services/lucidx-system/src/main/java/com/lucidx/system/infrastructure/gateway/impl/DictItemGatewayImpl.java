package com.lucidx.system.infrastructure.gateway.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.orm.handler.LxAuditorProvider;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.model.entity.DictItem;
import com.lucidx.system.infrastructure.dataobject.DictItemDO;
import com.lucidx.system.infrastructure.mapper.DictItemMapper;
import org.jspecify.annotations.Nullable;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

/**
 * 字典项持久化适配器。全局表，无租户列。
 */
@Component
public class DictItemGatewayImpl implements DictItemGateway {

	private static final Map<String, String> SORT_COLUMNS = Map.of(
		"sort_no", "sort_no",
		"label", "label",
		"value", "value",
		"status", "status",
		"created_at", "created_at");

	private final DictItemMapper dictItemMapper;

	private final LxAuditorProvider auditor;

	public DictItemGatewayImpl(DictItemMapper dictItemMapper, LxAuditorProvider auditor) {
		this.dictItemMapper = dictItemMapper;
		this.auditor = auditor;
	}

	@Override
	public Optional<DictItem> findById(long id) {
		return Optional.ofNullable(this.dictItemMapper.selectById(id)).map(DictItemConverter::toDomain);
	}

	@Override
	public Optional<DictItem> findByTypeAndValue(String typeCode, String value) {
		return Optional.ofNullable(this.dictItemMapper.selectOne(Wrappers.<DictItemDO>lambdaQuery()
			.eq(DictItemDO::getTypeCode, typeCode)
			.eq(DictItemDO::getValue, value)
			.last("limit 1"))).map(DictItemConverter::toDomain);
	}

	@Override
	public List<DictItem> lockByIds(List<Long> ids) {
		if (ids.isEmpty()) {
			return List.of();
		}
		return this.dictItemMapper.selectList(Wrappers.<DictItemDO>lambdaQuery()
			.in(DictItemDO::getId, ids).orderByAsc(DictItemDO::getId).last("FOR UPDATE"))
			.stream().map(DictItemConverter::toDomain).toList();
	}

	@Override
	public List<DictItem> lockByKeys(List<Key> keys) {
		return keys.isEmpty() ? List.of() : this.dictItemMapper.lockByKeys(keys).stream()
			.map(DictItemConverter::toDomain).toList();
	}

	@Override
	public PageResult<DictItem> page(String typeCode, String keyword, String status,
			int pageNum, int pageSize, String orderBy, String orderDirection) {
		LambdaQueryWrapper<DictItemDO> wrapper = baseQuery(typeCode, keyword, status);
		applyOrder(wrapper, orderBy, orderDirection);
		Page<DictItemDO> page = this.dictItemMapper.selectPage(new Page<>(pageNum, pageSize), wrapper);
		List<DictItem> records = page.getRecords().stream().map(DictItemConverter::toDomain).toList();
		return PageResult.of(records, page.getTotal(), pageNum, pageSize);
	}

	@Override
	public List<DictItem> exportRows(String typeCode, String keyword, String status, List<Long> ids,
			String orderBy, String direction) {
		LambdaQueryWrapper<DictItemDO> wrapper = baseQuery(typeCode, keyword, status);
		wrapper.in(!ids.isEmpty(), DictItemDO::getId, ids);
		applyOrder(wrapper, orderBy, direction);
		List<DictItemDO> rows = this.dictItemMapper.selectList(wrapper.last("LIMIT 1001"));
		if (rows.size() > 1000) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "单次导出最多 1000 项，请缩小查询范围");
		}
		return rows.stream().map(DictItemConverter::toDomain).toList();
	}

	@Override
	public List<DictItem> listActiveByType(String typeCode) {
		return this.dictItemMapper.selectList(Wrappers.<DictItemDO>lambdaQuery()
				.eq(DictItemDO::getTypeCode, typeCode)
				.eq(DictItemDO::getStatus, "ACTIVE")
				.orderByAsc(DictItemDO::getSortNo)
				.orderByAsc(DictItemDO::getId)).stream()
			.map(DictItemConverter::toDomain)
			.toList();
	}

	@Override
	public long countByType(String typeCode) {
		return this.dictItemMapper.selectCount(Wrappers.<DictItemDO>lambdaQuery()
			.eq(DictItemDO::getTypeCode, typeCode));
	}

	@Override
	public Map<String, Long> countByType() {
		QueryWrapper<DictItemDO> wrapper = new QueryWrapper<>();
		wrapper.select("type_code", "count(*) as item_count").groupBy("type_code");
		List<Map<String, Object>> rows = this.dictItemMapper.selectMaps(wrapper);
		Map<String, Long> result = new LinkedHashMap<>();
		for (Map<String, Object> row : rows) {
			Object code = firstPresent(row, "type_code", "TYPECODE", "typeCode");
			Object count = firstPresent(row, "item_count", "ITEMCOUNT", "itemCount");
			if (code != null && count instanceof Number number) {
				result.put(String.valueOf(code), number.longValue());
			}
		}
		return result;
	}

	@Override
	public void insert(DictItem dictItem) {
		try {
			this.dictItemMapper.insert(DictItemConverter.toDataObject(dictItem));
		}
		catch (DuplicateKeyException failure) {
			throw new ServiceException(ErrorCode.CONFLICT,
				"字典项值已存在: " + dictItem.getTypeCode() + "=" + dictItem.getValue(), failure);
		}
	}

	@Override
	public void update(DictItem dictItem) {
		int rows;
		try {
			rows = this.dictItemMapper.update(new DictItemDO(), Wrappers.<DictItemDO>lambdaUpdate()
				.eq(DictItemDO::getId, dictItem.getId())
				.set(DictItemDO::getLabel, dictItem.getLabel())
				.set(DictItemDO::getValue, dictItem.getValue())
				.set(DictItemDO::getSortNo, dictItem.getSortNo())
				.set(DictItemDO::getStatus, dictItem.getStatus())
				.set(DictItemDO::getRemark, dictItem.getRemark()));
		}
		catch (DuplicateKeyException failure) {
			throw new ServiceException(ErrorCode.CONFLICT, "同类型下的字典值已存在", failure);
		}
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "字典项不存在或已删除: " + dictItem.getId());
		}
	}

	@Override
	public void deleteById(long id) {
		int rows = this.dictItemMapper.deleteById(id);
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "字典项不存在或已删除: " + id);
		}
	}

	@Override
	public void deleteItems(List<Long> ids) {
		requireCount(this.dictItemMapper.deleteByIds(ids), ids.size());
	}

	@Override
	public void changeStatus(List<Long> ids, String status) {
		int rows = this.dictItemMapper.update(new DictItemDO(), Wrappers.<DictItemDO>lambdaUpdate()
			.in(DictItemDO::getId, ids).set(DictItemDO::getStatus, status));
		requireCount(rows, ids.size());
	}

	@Override
	public void importItems(List<DictItem> inserts, List<DictItem> updates) {
		String actor = this.auditor.currentAuditor();
		try {
			for (List<DictItem> batch : batches(inserts)) {
				List<DictItemDO> rows = batch.stream().map(DictItemConverter::toDataObject).toList();
				requireCount(this.dictItemMapper.insertRows(rows, actor), rows.size());
			}
			for (List<DictItem> batch : batches(updates)) {
				List<DictItemDO> rows = batch.stream().map(DictItemConverter::toDataObject).toList();
				requireCount(this.dictItemMapper.updateRows(rows, actor), rows.size());
			}
		}
		catch (DuplicateKeyException failure) {
			throw new ServiceException(ErrorCode.CONFLICT, "字典值已变化，整份文件未写入，请重新核对", failure);
		}
	}

	private static List<List<DictItem>> batches(List<DictItem> items) {
		List<List<DictItem>> result = new ArrayList<>();
		for (int start = 0; start < items.size(); start += 128) {
			result.add(items.subList(start, Math.min(start + 128, items.size())));
		}
		return result;
	}

	private static void requireCount(int actual, int expected) {
		if (expected == 0 || actual != expected) {
			throw new ServiceException(ErrorCode.CONFLICT, "字典项已变化，请刷新后重试");
		}
	}

	private LambdaQueryWrapper<DictItemDO> baseQuery(String typeCode, String keyword, String status) {
		String pattern = DictTypeGatewayImpl.pattern(keyword);
		return Wrappers.<DictItemDO>lambdaQuery()
			.eq(typeCode != null && !typeCode.isBlank(), DictItemDO::getTypeCode, typeCode)
			.and(pattern != null, wrapper -> wrapper
				.apply("lower(label) like lower({0})", pattern)
				.or()
				.apply("lower(value) like lower({0})", pattern))
			.eq(status != null && !status.isBlank(), DictItemDO::getStatus, status);
	}

	private void applyOrder(LambdaQueryWrapper<DictItemDO> wrapper, String orderBy, String orderDirection) {
		String column = SORT_COLUMNS.get(orderBy == null ? "" : orderBy.trim().toLowerCase());
		boolean desc = "DESC".equalsIgnoreCase(orderDirection);
		if (column == null) {
			wrapper.orderByAsc(DictItemDO::getSortNo).orderByAsc(DictItemDO::getId);
			return;
		}
		switch (column) {
			case "label" -> order(wrapper, desc, DictItemDO::getLabel);
			case "value" -> order(wrapper, desc, DictItemDO::getValue);
			case "status" -> order(wrapper, desc, DictItemDO::getStatus);
			case "created_at" -> order(wrapper, desc, DictItemDO::getCreatedAt);
			default -> order(wrapper, desc, DictItemDO::getSortNo);
		}
		wrapper.orderByAsc(DictItemDO::getId);
	}

	private void order(LambdaQueryWrapper<DictItemDO> wrapper, boolean desc,
			com.baomidou.mybatisplus.core.toolkit.support.SFunction<DictItemDO, ?> column) {
		if (desc) {
			wrapper.orderByDesc(column);
		}
		else {
			wrapper.orderByAsc(column);
		}
	}

	private @Nullable Object firstPresent(Map<String, Object> row, String... keys) {
		for (String key : keys) {
			if (row.containsKey(key)) {
				return row.get(key);
			}
		}
		return null;
	}
}
