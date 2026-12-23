package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.TenantCreateCmd;
import com.lucidx.system.app.dto.TenantStatusCmd;
import com.lucidx.system.app.dto.TenantUpdateCmd;
import org.jspecify.annotations.Nullable;

/**
 * 租户写用例。
 */
public interface TenantCommandService {

	/**
	 * 建租户，返回雪花主键；编码重复抛 {@code ErrorCode.CONFLICT}
	 */
	long create(TenantCreateCmd cmd);

	/**
	 * 改名称 / 有效期 / 人数上限 / 联系人信息
	 */
	void update(TenantUpdateCmd cmd);

	/**
	 * 启停：状态变化时 {@code sessionVersion} +1，让在线令牌失效
	 */
	void changeStatus(TenantStatusCmd cmd);

	/**
	 * 物理删除；平台租户不可删
	 */
	void delete(long tenantId);

	void delete(long tenantId, @Nullable String expectedRevision);
}
