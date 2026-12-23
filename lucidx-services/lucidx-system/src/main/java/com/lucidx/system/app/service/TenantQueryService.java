package com.lucidx.system.app.service;

import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.TenantPageQuery;
import com.lucidx.system.app.vo.TenantDeletionVO;
import com.lucidx.system.app.vo.TenantVO;

/**
 * 租户读用例：既服务前端，也服务 auth 的内部契约。
 */
public interface TenantQueryService {

	PageResult<TenantVO> page(TenantPageQuery query);

	TenantVO detail(long tenantId);

	TenantDeletionVO deletion(long tenantId);

	/**
	 * auth 登录用：按企业编码取认证快照；不存在抛 {@code ErrorCode.NOT_FOUND}
	 */
	TenantInfoDTO snapshotByCode(String tenantCode);

	/**
	 * 网关/会话核对用：按主键取认证快照
	 */
	TenantInfoDTO snapshotById(long tenantId);
}
