package com.lucidx.system.app.service;

import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.UserPageQuery;
import com.lucidx.system.app.vo.UserPageVO;
import com.lucidx.system.app.vo.UserRolesVO;
import com.lucidx.system.app.vo.UserVO;

/**
 * 用户读用例：服务前端与 auth 内部契约。
 */
public interface UserQueryService {

	PageResult<UserVO> page(UserPageQuery query);

	UserPageVO managementPage(UserPageQuery query);

	UserRolesVO roleBindings(long userId);

	/**
	 * 详情会带上角色主键列表
	 */
	UserVO detail(long userId);

	/**
	 * 登录：企业编码 + 用户名，跨租户
	 */
	UserAuthSnapshotDTO snapshotForAuthentication(String tenantCode, String username);

	/**
	 * 刷新令牌：按主键跨租户
	 */
	UserAuthSnapshotDTO snapshotById(long userId);

	long userSessionVersion(long userId);
}
