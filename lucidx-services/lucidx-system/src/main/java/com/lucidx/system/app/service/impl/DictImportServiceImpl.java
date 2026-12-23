package com.lucidx.system.app.service.impl;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.service.DictImportService;
import com.lucidx.system.app.service.support.DictCsvCodec;
import com.lucidx.system.app.service.support.DictCsvCodec.Row;
import com.lucidx.system.app.service.support.DictWriteAccess;
import com.lucidx.system.app.vo.DictImportErrorVO;
import com.lucidx.system.app.vo.DictImportResultVO;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.gateway.DictItemGateway.Key;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictItem;
import com.lucidx.system.domain.model.entity.DictType;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 先校验完整文件，再按类型和值批量匹配。全部写入共用一次事务。 */
@Service
@Transactional
public class DictImportServiceImpl implements DictImportService {

	private final DictTypeGateway types;
	private final DictItemGateway items;

	public DictImportServiceImpl(DictTypeGateway types, DictItemGateway items) {
		this.types = types;
		this.items = items;
	}

	@Override
	public DictImportResultVO importCsv(byte[] content, boolean upsert) {
		return process(content, upsert, null);
	}

	@Override
	public DictImportResultVO importCsv(byte[] content, boolean upsert, @Nullable String typeCode) {
		return process(content, upsert, typeCode);
	}

	private DictImportResultVO process(byte[] content, boolean upsert, @Nullable String scope) {
		DictWriteAccess.requirePlatform();
		List<Row> rows = DictCsvCodec.read(content);
		DictImportResultVO result = new DictImportResultVO();
		result.setTotalRows(rows.size());
		List<Key> keys = rows.stream().map(DictImportServiceImpl::key)
			.filter(key -> scope == null || scope.equals(key.typeCode())).distinct().toList();
		Set<String> codes = keys.stream().map(Key::typeCode).collect(Collectors.toSet());
		Map<String, DictType> known = this.types.lockForItems(codes).stream()
			.collect(Collectors.toMap(DictType::getTypeCode, Function.identity()));
		Map<Key, DictItem> stored = this.items.lockByKeys(keys).stream()
			.collect(Collectors.toMap(item -> new Key(item.getTypeCode(), item.getValue()), Function.identity()));

		Set<Key> seen = new HashSet<>();
		List<DictItem> inserts = new ArrayList<>();
		List<DictItem> updates = new ArrayList<>();
		for (Row row : rows) {
			Key key = key(row);
			try {
				if (scope != null && !scope.equals(key.typeCode())) {
					throw new ServiceException(ErrorCode.PARAM_INVALID, "类型编码与当前字典类型不一致");
				}
				DictType type = known.get(key.typeCode());
				if (type == null) {
					throw new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在，请先创建类型");
				}
				if (!seen.add(key)) {
					throw new ServiceException(ErrorCode.CONFLICT, "同一类型的字典值在文件内重复");
				}
				DictItem original = stored.get(key);
				if (original != null && !upsert) {
					throw new ServiceException(ErrorCode.CONFLICT, "字典项值已存在，请核对导入模式");
				}
				DictItem target = prepare(row, type, key, original);
				(original == null ? inserts : updates).add(target);
			}
			catch (ServiceException failure) {
				result.getErrors().add(new DictImportErrorVO(row.line(), failure.getMessage()));
			}
		}
		if (!result.getErrors().isEmpty()) {
			result.setFailureCount(result.getErrors().size());
			return result;
		}
		this.items.importItems(inserts, updates);
		result.setSuccessCount(inserts.size());
		result.setUpdateCount(updates.size());
		return result;
	}

	private static Key key(Row row) {
		return new Key(row.fields().get(0).trim(), row.fields().get(2).trim());
	}

	private static DictItem prepare(Row row, DictType type, Key key, @Nullable DictItem original) {
		List<String> values = row.fields();
		String sort = values.get(3).trim();
		int rank;
		try {
			rank = sort.isEmpty() ? 0 : Integer.parseInt(sort);
		}
		catch (NumberFormatException failure) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "排序必须是有效整数", failure);
		}
		String name = values.get(1);
		String remark = values.get(5);
		DictItem target = original == null
				? DictItem.create(IdGenerator.nextId(), key.typeCode(), name, key.value(), rank, remark)
				: original.update(name, key.value(), rank, remark, type.isSystemFlag());
		String status = values.get(4).trim();
		return target.changeStatus(status.isEmpty() ? "ACTIVE" : status);
	}
}
