package com.lucidx.system.app.vo;

import java.util.List;

/** 用户已绑定的完整角色清单，独立于候选角色的分页。 */
public record UserRolesVO(Long userId, boolean readOnly, List<Item> roles) {

	public UserRolesVO {
		roles = List.copyOf(roles);
	}

	public record Item(Long id, String roleCode, String roleName, String status) {
	}
}
