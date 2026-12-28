package com.lucidx.common.identity;

/** SCIM 开通端口；实现必须保证租户隔离、幂等和可审计同步结果。 */
public interface ScimProvisioner {

	ScimResult apply(ScimCommand command);
}
