package com.lucidx.common.resilience;

/** 目标必须由服务端选择，不使用 URL、租户或用户输入作为连接池或指标名称。 */
public enum Target {
	AUTH,
	GATEWAY,
	AI_GATEWAY,
	JWKS,
	AUDIT
}
