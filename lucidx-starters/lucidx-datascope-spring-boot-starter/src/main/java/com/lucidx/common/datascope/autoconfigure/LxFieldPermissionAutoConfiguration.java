package com.lucidx.common.datascope.autoconfigure;

import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.permission.FieldPolicyProvider;
import com.lucidx.common.permission.FieldPolicySnapshot;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * 字段权限不要求 ORM 或 Servlet 环境；策略提供方延迟解析，默认全隐藏且不可写。
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "lucidx.datascope.fields", name = "enabled", matchIfMissing = true)
public class LxFieldPermissionAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    public FieldPolicyProvider lxFieldPolicyProvider() {
        return FieldPolicySnapshot::deny;
    }

    @Bean
    @ConditionalOnMissingBean
    public FieldGuard lxFieldGuard(ObjectProvider<FieldPolicyProvider> provider) {
        return new FieldGuard(operation -> provider.getObject().currentPolicy(operation));
    }
}
