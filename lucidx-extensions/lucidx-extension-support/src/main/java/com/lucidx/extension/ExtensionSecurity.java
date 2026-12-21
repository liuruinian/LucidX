package com.lucidx.extension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.lucidx.common.audit.aspect.AuditAspect;
import com.lucidx.common.datascope.LxDataScopeInnerInterceptor;
import com.lucidx.common.permission.DataScopePolicyProvider;

/** 显式要求宿主提供实际数据范围拦截器和审计切面。仅在某个扩展启用时导入。 */
@Configuration(proxyBeanMethods = false)
public class ExtensionSecurity {
    @Bean
    ExtensionAccess extensionAccess(
        DataScopePolicyProvider policies,
        LxDataScopeInnerInterceptor requiredInterceptor,
        AuditAspect requiredAudit
    ) {
        return new ExtensionAccess(policies);
    }
}
