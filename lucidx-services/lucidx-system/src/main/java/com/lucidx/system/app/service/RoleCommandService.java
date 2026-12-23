package com.lucidx.system.app.service;

import java.util.List;

import com.lucidx.system.app.dto.RoleCreateCmd;
import com.lucidx.system.app.dto.RoleUpdateCmd;
import com.lucidx.system.app.vo.RoleDiffVO;

/**
 * 角色写用例。
 */
public interface RoleCommandService {

	long create(RoleCreateCmd cmd);

	void update(RoleUpdateCmd cmd);

	/**
	 * 删除角色；受保护角色抛 {@code OPERATION_REJECTED}，成功后递增租户会话版本
	 */
	void delete(long roleId);

	/**
	 * 授权（写时展开）：把勾选节点扩展成闭包后整体替换，成功后递增租户会话版本。
	 *
	 * @param roleId      角色主键
	 * @param selectedIds 前端勾选的资源节点（父节点即可）
	 * @return 实际落库的授权数量
	 */
	int assignResources(long roleId, List<Long> selectedIds);

	/**
	 * 差集预览：不落库，只返回 added / removed / total
	 */
	RoleDiffVO previewResources(long roleId, List<Long> selectedIds);

	/** 按精确快照保存，原始授权变化时拒绝覆盖。 */
	int assignSnapshot(long roleId, List<Long> selectedIds, List<Long> expectedIds);

	RoleDiffVO previewSnapshot(long roleId, List<Long> selectedIds, List<Long> expectedIds);
}
