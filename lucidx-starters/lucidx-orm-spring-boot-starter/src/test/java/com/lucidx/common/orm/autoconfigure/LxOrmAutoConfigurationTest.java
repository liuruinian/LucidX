package com.lucidx.common.orm.autoconfigure;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.lucidx.common.orm.tenant.LxTenantIgnoreInnerInterceptor;
import com.lucidx.common.tenant.IsolationStrategy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import javax.sql.DataSource;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("orm starter 自动装配四件套")
class LxOrmAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(LxOrmAutoConfiguration.class))
            .withBean(DataSource.class, () -> mock(DataSource.class));

    @Test
    @DisplayName("有 DataSource 时装配全部 Bean，拦截器顺序为「豁免判断 → 租户 → 分页」")
    void shouldAssembleBeansWithTenantBeforePagination() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(TenantLineHandler.class);
            assertThat(context).hasSingleBean(MetaObjectHandler.class);
            assertThat(context).hasSingleBean(IsolationStrategy.class);
            assertThat(context).hasSingleBean(MybatisPlusInterceptor.class);

            List<InnerInterceptor> innerInterceptors = context.getBean(MybatisPlusInterceptor.class).getInterceptors();
            assertThat(innerInterceptors).hasSize(3);
            assertThat(innerInterceptors.get(0))
                    .as("豁免判断必须最先执行，否则租户条件已经拼上")
                    .isInstanceOf(LxTenantIgnoreInnerInterceptor.class);
            assertThat(innerInterceptors.get(1))
                    .as("租户条件必须在分页之前，否则分页总数会绕过租户条件")
                    .isInstanceOf(TenantLineInnerInterceptor.class);
            assertThat(innerInterceptors.get(2)).isInstanceOf(PaginationInnerInterceptor.class);
        });
    }

    @Test
    @DisplayName("类路径没有 DataSource 时不装配")
    void shouldNotAssembleWithoutDataSource() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(LxOrmAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader(DataSource.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(TenantLineHandler.class);
                    assertThat(context).doesNotHaveBean(MybatisPlusInterceptor.class);
                });
    }

    @Test
    @DisplayName("enabled=false 时整体不装配")
    void shouldNotAssembleWhenDisabled() {
        runner.withPropertyValues("lucidx.orm.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(MybatisPlusInterceptor.class);
                    assertThat(context).doesNotHaveBean(TenantLineHandler.class);
                });
    }

    @Test
    @DisplayName("可关闭分页拦截器")
    void shouldAllowDisablingPagination() {
        runner.withPropertyValues("lucidx.orm.pagination-enabled=false")
                .run(context -> {
                    List<InnerInterceptor> innerInterceptors =
                            context.getBean(MybatisPlusInterceptor.class).getInterceptors();
                    assertThat(innerInterceptors).hasSize(2);
                    assertThat(innerInterceptors.get(1)).isInstanceOf(TenantLineInnerInterceptor.class);
                });
    }

    @Test
    @DisplayName("业务自定义 TenantLineHandler / 审计主体可覆盖默认实现")
    void shouldBackOffWhenUserProvidesBean() {
        TenantLineHandler custom = mock(TenantLineHandler.class);
        runner.withBean(TenantLineHandler.class, () -> custom)
                .withBean("customAuditorProvider", com.lucidx.common.orm.handler.LxAuditorProvider.class,
                        () -> (com.lucidx.common.orm.handler.LxAuditorProvider) () -> "alice")
                .run(context -> {
                    assertThat(context.getBean(TenantLineHandler.class)).isSameAs(custom);
                    assertThat(context.getBean(com.lucidx.common.orm.handler.LxAuditorProvider.class)
                            .currentAuditor()).isEqualTo("alice");
                });
    }
}
