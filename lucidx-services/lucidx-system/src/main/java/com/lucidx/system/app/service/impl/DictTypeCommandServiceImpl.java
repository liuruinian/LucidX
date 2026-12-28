package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.dto.DictTypeCreateCmd;
import com.lucidx.system.app.dto.DictTypeUpdateCmd;
import com.lucidx.system.app.service.DictTypeCommandService;
import com.lucidx.system.app.service.support.DictRevision;
import com.lucidx.system.app.service.support.DictWriteAccess;
import com.lucidx.system.domain.gateway.DictItemGateway;
import com.lucidx.system.domain.gateway.DictTypeGateway;
import com.lucidx.system.domain.model.entity.DictType;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字典类型写用例实现。
 *
 * <p>版本校验与删除前置检查在同一事务内完成，避免并发写入破坏字典一致性。</p>
 */
@Service
public class DictTypeCommandServiceImpl implements DictTypeCommandService {

	private final DictTypeGateway dictTypeGateway;
	private final DictItemGateway dictItemGateway;

	public DictTypeCommandServiceImpl(DictTypeGateway dictTypeGateway, DictItemGateway dictItemGateway) {
		this.dictTypeGateway = dictTypeGateway;
		this.dictItemGateway = dictItemGateway;
	}

	@Override
	@Transactional
	public long create(DictTypeCreateCmd cmd) {
		DictWriteAccess.requirePlatform();
		DictType dictType = DictType.create(IdGenerator.nextId(), cmd.getTypeCode(),
			cmd.getTypeName(), cmd.getDescription());
		this.dictTypeGateway.insert(dictType);
		return dictType.getId();
	}

	@Override
	@Transactional
	public void update(DictTypeUpdateCmd cmd) {
		DictWriteAccess.requirePlatform();
		DictType current = require(cmd.getId(), cmd.getExpectedRevision());
		DictType updated = current.updateProfile(cmd.getTypeName(), cmd.getDescription());
		if (cmd.getStatus() != null && !cmd.getStatus().isBlank()) {
			updated = updated.changeStatus(cmd.getStatus());
		}
		this.dictTypeGateway.update(updated);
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
		DictType dictType = require(id, expectedRevision);
		dictType.checkDeletable();
		// 独占锁与字典项写入使用的共享锁互斥，确保数量检查与删除之间不会新增字典项。
		if (this.dictItemGateway.countByType(dictType.getTypeCode()) > 0) {
			throw new ServiceException(ErrorCode.CONFLICT,
				"字典类型下仍存在字典项，请先迁移或删除子项: " + dictType.getTypeCode());
		}
		this.dictTypeGateway.deleteById(id);
	}

	private DictType require(long id, @Nullable String expectedRevision) {
		// 行锁覆盖版本校验与后续更新，避免检查结束后被并发修改。
		DictType current = this.dictTypeGateway.findForUpdate(id)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "字典类型不存在: " + id));
		if (expectedRevision != null) {
			long count = this.dictItemGateway.countByType(current.getTypeCode());
			DictRevision.check(DictRevision.type(current, count), expectedRevision);
		}
		return current;
	}
}
