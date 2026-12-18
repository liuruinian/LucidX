package com.lucidx.common.datascope.autoconfigure;

import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;
import com.lucidx.common.datascope.LxDataScopeInnerInterceptor;
import com.lucidx.common.permission.DataScopePolicyProvider;
import com.lucidx.common.permission.DataScopeTable;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LxDataScopeAutoConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(LxDataScopeAutoConfiguration.class));

    @Test
    void defaultAssemblyAndFailClosedProvider() {
        runner.withBean(DataScopeTable.class, () -> DataScopeTable.standard("orders")).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(LxDataScopeInnerInterceptor.class).hasSingleBean(DataScopePolicyProvider.class);
            assertThatThrownBy(() -> context.getBean(DataScopePolicyProvider.class).currentPolicy("order:read"))
                .hasMessage("未配置可信数据权限策略提供方");
            assertThat(getClass().getClassLoader().getResource("META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")).isNotNull();
        });
    }

    @Test
    void absentOrmDoesNotAssemble() {
        runner.withClassLoader(new FilteredClassLoader(InnerInterceptor.class)).run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(LxDataScopeInnerInterceptor.class).doesNotHaveBean(DataScopePolicyProvider.class);
        });
    }

    @Test
    void disablingEntireStarterAndSqlIndependently() {
        runner.withPropertyValues("lucidx.datascope.enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean(LxDataScopeInnerInterceptor.class).doesNotHaveBean(DataScopePolicyProvider.class);
        });
        runner.withPropertyValues("lucidx.datascope.sql-enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean(LxDataScopeInnerInterceptor.class).hasSingleBean(DataScopePolicyProvider.class);
        });
    }

    @Test
    void customBeansOverrideDefaults() {
        DataScopePolicyProvider provider = permission -> null;
        var interceptor = new LxDataScopeInnerInterceptor(provider, List.of());
        runner.withBean(DataScopePolicyProvider.class, () -> provider)
            .withBean(LxDataScopeInnerInterceptor.class, () -> interceptor).run(context -> {
                assertThat(context.getBean(DataScopePolicyProvider.class)).isSameAs(provider);
                assertThat(context.getBean(LxDataScopeInnerInterceptor.class)).isSameAs(interceptor);
            });
    }
}
