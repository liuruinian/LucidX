package com.lucidx.common.identity;

/** 企业身份协议；协议细节由对应适配器实现。 */
public enum IdentityProtocol {
	OIDC,
	SAML,
	LDAP
}
