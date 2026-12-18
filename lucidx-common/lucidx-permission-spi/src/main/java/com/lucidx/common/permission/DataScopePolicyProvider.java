package com.lucidx.common.permission;

/**
 * 必须从已认证主体解析策略并校验最新版本；不接受请求参数自报范围或任意 SQL。
 */
@FunctionalInterface
public interface DataScopePolicyProvider {
    DataScopePolicy currentPolicy(String permission);
}
