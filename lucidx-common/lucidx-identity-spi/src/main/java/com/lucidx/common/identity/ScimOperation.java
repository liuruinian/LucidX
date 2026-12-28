package com.lucidx.common.identity;

/** SCIM 同步操作；CREATE 可先生成本地用户，UPDATE/DEACTIVATE 必须定位已有用户。 */
public enum ScimOperation {
	CREATE,
	UPDATE,
	DEACTIVATE
}
