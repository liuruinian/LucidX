package com.lucidx.system.app.vo;

import java.util.List;

/**
 * 角色授权视图。树可包含仅用于还原路径的父节点，只有可选集合内的资源能授予。
 */
public record RoleGrantVO(long roleId, boolean readOnly, List<Long> resourceIds,
		List<Long> selectableIds, List<ResourceVO> tree) {

	public RoleGrantVO {
		resourceIds = List.copyOf(resourceIds);
		selectableIds = List.copyOf(selectableIds);
		tree = List.copyOf(tree);
	}
}
