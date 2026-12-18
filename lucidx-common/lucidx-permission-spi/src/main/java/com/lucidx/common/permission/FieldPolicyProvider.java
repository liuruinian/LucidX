package com.lucidx.common.permission;

/**
 * 从当前已认证身份取得服务端操作级策略。失效、远端失败不得回退原文或可写。
 */
@FunctionalInterface
public interface FieldPolicyProvider {
    FieldPolicySnapshot currentPolicy(String operation);
}
