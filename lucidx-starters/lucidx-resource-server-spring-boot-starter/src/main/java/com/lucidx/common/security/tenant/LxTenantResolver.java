package com.lucidx.common.security.tenant;

import com.lucidx.common.tenant.LxTenant;
import org.jspecify.annotations.Nullable;

import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * 从已验签的 JWT 构建租户身份的 SPI。
 *
 * <p>默认实现（{@link ClaimBasedTenantResolver}）只看 claims；S3 会提供基于
 * {@code lucidx-system} 租户表的实现，用它完成「租户停用/到期/session_version 校验」与
 * 「超管代入时的目标租户解析」。</p>
 *
 * <p>返回值语义：{@code null} 表示该 token 不带租户身份（例如平台级客户端凭证），
 * 此时不建立租户上下文——需要租户的 SQL 会在 {@code TenantContextHolder.require()} 处失败（fail closed）。</p>
 */
@FunctionalInterface
public interface LxTenantResolver {

	/**
	 * @param authentication     已验签的认证对象
	 * @param targetTenantHeader 超管代入时携带的目标租户请求头（可能为 null）
	 */
	@Nullable LxTenant resolve(JwtAuthenticationToken authentication, @Nullable String targetTenantHeader);
}
