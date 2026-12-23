package com.lucidx.system.app.service.impl;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.dto.DictBatchDeleteCmd;
import com.lucidx.system.app.dto.DictBatchStatusCmd;
import com.lucidx.system.app.dto.DictItemCreateCmd;
import com.lucidx.system.app.dto.DictItemUpdateCmd;
import com.lucidx.system.app.service.DictItemCommandService;
import com.lucidx.system.app.service.support.DictRevision;
import com.lucidx.system.app.service.support.DictWriteAccess;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictItem;
import com.lucidx.system.domain.model.entity.DictType;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字典项写用例实现。
 */
@Service
public class DictItemCommandServiceImpl implements DictItemCommandService {

	private final DictItemGateway dictItemGateway;
	private final DictTypeGateway dictTypeGateway;

	public DictItemCommandServiceImpl(DictItemGateway dictItemGateway, DictTypeGateway dictTypeGateway) {
		this.dictItemGateway = dictItemGateway;
		this.dictTypeGateway = dictTypeGateway;
	}

	@Override
	@Transactional
	public long create(DictItemCreateCmd cmd) {
		DictWriteAccess.requirePlatform();
		DictItem dictItem = DictItem.create(IdGenerator.nextId(), cmd.getTypeCode(), cmd.getLabel(),
			cmd.getValue(), cmd.getSortNo(), cmd.getRemark());
		if (this.dictTypeGateway.lockForItems(Set.of(dictItem.getTypeCode())).isEmpty()) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在，请重新加载");
		}
		if (cmd.getStatus() != null) {
			dictItem = dictItem.changeStatus(cmd.getStatus());
		}
		this.dictItemGateway.insert(dictItem);
		return dictItem.getId();
	}

	@Override
	@Transactional
	public void update(DictItemUpdateCmd cmd) {
		DictWriteAccess.requirePlatform();
		DictItem current = require(cmd.getId(), cmd.getExpectedRevision());
		DictType type = requireType(current.getTypeCode());
		DictItem updated = current.update(cmd.getLabel(), cmd.getValue(), cmd.getSortNo(),
			cmd.getRemark(), type.isSystemFlag());
		if (cmd.getStatus() != null && !cmd.getStatus().isBlank()) {
			updated = updated.changeStatus(cmd.getStatus());
		}
		this.dictItemGateway.update(updated);
	}

	@Override
	@Transactional
	public void delete(long id) {
		remove(id, null);
	}

	@Override
	@Transactional
	public void delete(long id, @Nullable String expectedRevision) {
		remove(id, expectedRevision);
	}

	private void remove(long id, @Nullable String expectedRevision) {
		DictWriteAccess.requirePlatform();
		DictItem dictItem = require(id, expectedRevision);
		DictType type = requireType(dictItem.getTypeCode());
		dictItem.checkDeletable(type.isSystemFlag());
		this.dictItemGateway.deleteById(id);
	}

	@Override
	@Transactional
	public void changeStatus(List<Long> ids, String status) {
		setStatus(checked(ids, null, null), status);
	}

	@Override
	@Transactional
	public void changeStatus(DictBatchStatusCmd cmd) {
		setStatus(checked(cmd.getIds(), cmd.getTypeCode(), cmd.getExpectedRevisions()), cmd.getStatus());
	}

	private void setStatus(List<DictItem> items, String status) {
		String target = items.getFirst().changeStatus(status).getStatus();
		List<Long> ids = items.stream().filter(item -> !target.equals(item.getStatus())).map(DictItem::getId).toList();
		if (!ids.isEmpty()) {
			this.dictItemGateway.changeStatus(ids, target);
		}
	}

	@Override
	@Transactional
	public void batchDelete(List<Long> ids) {
		removeItems(checked(ids, null, null));
	}

	@Override
	@Transactional
	public void batchDelete(DictBatchDeleteCmd cmd) {
		removeItems(checked(cmd.getIds(), cmd.getTypeCode(), cmd.getExpectedRevisions()));
	}

	private void removeItems(List<DictItem> items) {
		DictItem first = items.getFirst();
		first.checkDeletable(requireType(first.getTypeCode()).isSystemFlag());
		this.dictItemGateway.deleteItems(items.stream().map(DictItem::getId).toList());
	}

	private DictItem require(long id, @Nullable String revision) {
		List<DictItem> rows = this.dictItemGateway.lockByIds(List.of(id));
		if (rows.isEmpty()) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "字典项不存在或已删除");
		}
		DictItem current = rows.getFirst();
		DictRevision.check(DictRevision.item(current), revision);
		return current;
	}

	private DictType requireType(String typeCode) {
		return this.dictTypeGateway.findByCode(typeCode)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在: " + typeCode));
	}

	private List<DictItem> checked(List<Long> ids, @Nullable String type, @Nullable Map<Long, String> revisions) {
		DictWriteAccess.requirePlatform();
		if (ids == null || ids.isEmpty() || ids.size() > 500 || ids.stream().anyMatch(id -> id == null || id <= 0)
				|| ids.stream().distinct().count() != ids.size()) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "请选择 1 至 500 个不同字典项");
		}
		List<DictItem> items = this.dictItemGateway.lockByIds(ids);
		if (items.size() != ids.size()) {
			throw new ServiceException(ErrorCode.CONFLICT, "所选字典项已变化，请重新查询");
		}
		String code = type == null ? items.getFirst().getTypeCode() : type;
		if (items.stream().anyMatch(item -> !code.equals(item.getTypeCode()))) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "一次只能处理同一字典类型的字典项");
		}
		if (revisions != null) {
			if (!revisions.keySet().equals(Set.copyOf(ids))
					|| revisions.values().stream().anyMatch(value -> value == null)) {
				throw new ServiceException(ErrorCode.CONFLICT, "所选字典项版本不完整，请重新查询");
			}
			for (DictItem item : items) {
				DictRevision.check(DictRevision.item(item), revisions.get(item.getId()));
			}
		}
		return items;
	}
}
