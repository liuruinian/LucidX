package com.lucidx.system.app.service.support;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;

/** 全局字典由平台维护。资源授权不能把共享配置的写权限转给企业或代入身份。 */
public final class DictWriteAccess {

	private DictWriteAccess() {
	}

	public static void requirePlatform() {
		LxTenant tenant = TenantContextHolder.require();
		if (!LxConstants.PLATFORM_TENANT_CODE.equals(tenant.tenantCode())
				|| tenant.actingBy() != null || tenant.isolation() != IsolationMode.ROW) {
			throw new ServiceException(ErrorCode.FORBIDDEN, "全局字典仅允许平台维护");
		}
	}
}
