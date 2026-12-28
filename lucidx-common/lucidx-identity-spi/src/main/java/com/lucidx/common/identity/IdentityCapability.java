package com.lucidx.common.identity;

/** 企业身份扩展能力；每项能力必须独立开关、独立发布。 */
public enum IdentityCapability {
	TENANT_IDP,
	MFA,
	SCIM,
	LDAP,
	SAML
}
