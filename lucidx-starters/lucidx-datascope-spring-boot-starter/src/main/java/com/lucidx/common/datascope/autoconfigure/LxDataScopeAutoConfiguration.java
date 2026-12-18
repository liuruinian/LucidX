package com.lucidx.common.datascope.autoconfigure;

import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.LxDataScopeInnerInterceptor;
import com.lucidx.common.permission.DataScopePolicyProvider;
import com.lucidx.common.permission.DataScopeTable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * 只装配数据权限适配；ORM 消费 InnerInterceptor 扩展，避免 Starter 相互依赖。
 */
@AutoConfiguration(beforeName = "com.lucidx.common.orm.autoconfigure.LxOrmAutoConfiguration")
@ConditionalOnClass(InnerInterceptor.class)
@ConditionalOnProperty(prefix = "lucidx.datascope", name = "enabled", matchIfMissing = true)
public class LxDataScopeAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    public DataScopePolicyProvider lxDataScopePolicyProvider() {
        return permission -> {
            throw new ServiceException(ErrorCode.FORBIDDEN, "未配置可信数据权限策略提供方");
        };
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "lucidx.datascope", name = "sql-enabled", matchIfMissing = true)
    public LxDataScopeInnerInterceptor lxDataScopeInnerInterceptor(ObjectProvider<DataScopePolicyProvider> provider,
                                                                   ObjectProvider<DataScopeTable> tables) {
        // 策略提供方可能依赖 MyBatis 网关，首次执行 SQL 时才解析，避免 SqlSessionFactory 装配循环。
        return new LxDataScopeInnerInterceptor(permission -> provider.getObject().currentPolicy(permission),
            tables.orderedStream().toList());
    }
}
