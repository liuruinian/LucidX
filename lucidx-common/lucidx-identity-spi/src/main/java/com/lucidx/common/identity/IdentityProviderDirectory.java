package com.lucidx.common.identity;

import java.util.List;
import java.util.Optional;

/** 租户身份提供方目录端口；实现必须按 tenantId 隔离。 */
public interface IdentityProviderDirectory {

	Optional<IdentityProviderRef> find(long tenantId, String providerId);

	List<IdentityProviderRef> list(long tenantId);
}
