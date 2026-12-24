package com.lucidx.system.app.service.support;

import com.lucidx.common.tenant.LxTenant;

/** 已通过 API-Key HMAC 验证的开发者门户身份；不包含 Secret 或密文。 */
public record DeveloperPrincipal(long bindId, LxTenant tenant, String appKey, long userId,
		String username, String nickname) {

	@Override
	public String toString() {
		return "DeveloperPrincipal[bindId=" + this.bindId + ", appKey=" + this.appKey + "]";
	}
}
