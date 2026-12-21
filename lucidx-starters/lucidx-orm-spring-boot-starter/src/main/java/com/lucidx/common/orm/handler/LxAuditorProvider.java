package com.lucidx.common.orm.handler;

import org.jspecify.annotations.Nullable;

/**
 * 审计主体提供者：ORM 层不知道「当前登录人是谁」，由接入方实现并注入。
 *
 * <p>默认实现取租户上下文里的 {@code actingBy}（超管代入场景）或 {@code tenantCode}；
 * S3 接入认证后，业务模块提供基于 SecurityContext 的实现即可覆盖默认值。</p>
 */
@FunctionalInterface
public interface LxAuditorProvider {

	/**
	 * @return 审计主体；返回 {@code null} 表示当前没有主体（如定时任务），此时不写审计字段
	 */
	@Nullable String currentAuditor();
}
