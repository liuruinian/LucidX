package com.lucidx.common.orm.autoconfigure;

import java.util.List;

import javax.sql.DataSource;

import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.lucidx.common.orm.strategy.RowIsolationStrategy;
import com.lucidx.common.orm.tenant.LxTenantIgnoreInnerInterceptor;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.IsolationStrategy;
import com.lucidx.common.tenant.IsolationStrategyRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("orm starter 自动装配四件套")
class LxOrmAutoConfigurationTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(LxOrmAutoConfiguration.class))
		.withBean(DataSource.class, () -> mock(DataSource.class));

	@Test
	@DisplayName("有 DataSource 时装配全部 Bean，拦截器顺序为「豁免判断 → 租户 → 分页」")
	void shouldAssembleBeansWithTenantBeforePagination() {
		this.runner.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasSingleBean(TenantLineHandler.class);
			assertThat(context).hasSingleBean(MetaObjectHandler.class);
			assertThat(context).hasSingleBean(IsolationStrategy.class);
			assertThat(context).hasSingleBean(IsolationStrategyRegistry.class);
			assertThat(context.getBean(IsolationStrategy.class)).isInstanceOf(RowIsolationStrategy.class);
			assertThat(context.getBean(IsolationStrategyRegistry.class).require(IsolationMode.ROW))
				.isSameAs(context.getBean(IsolationStrategy.class));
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
		this.runner.withPropertyValues("lucidx.orm.enabled=false")
			.run(context -> {
				assertThat(context).hasNotFailed();
				assertThat(context).doesNotHaveBean(MybatisPlusInterceptor.class);
				assertThat(context).doesNotHaveBean(TenantLineHandler.class);
			});
	}

	@Test
	@DisplayName("可关闭分页拦截器")
	void shouldAllowDisablingPagination() {
		this.runner.withPropertyValues("lucidx.orm.pagination-enabled=false")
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
		this.runner.withBean(TenantLineHandler.class, () -> custom)
			.withBean("customAuditorProvider", com.lucidx.common.orm.handler.LxAuditorProvider.class,
				() -> (com.lucidx.common.orm.handler.LxAuditorProvider) () -> "alice")
			.run(context -> {
				assertThat(context.getBean(TenantLineHandler.class)).isSameAs(custom);
				assertThat(context.getBean(com.lucidx.common.orm.handler.LxAuditorProvider.class)
					.currentAuditor()).isEqualTo("alice");
			});
	}

	@Test
	@DisplayName("自定义 SCHEMA 策略与默认 ROW 共存并由注册表选择")
	void shouldKeepDefaultRowWhenCustomSchemaStrategyExists() {
		IsolationStrategy schema = mock(IsolationStrategy.class);
		when(schema.mode()).thenReturn(IsolationMode.SCHEMA);
		this.runner.withBean(IsolationStrategy.class, () -> schema).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBeansOfType(IsolationStrategy.class)).hasSize(2);
			IsolationStrategyRegistry registry = context.getBean(IsolationStrategyRegistry.class);
			assertThat(registry.supportedModes()).containsExactly(IsolationMode.ROW, IsolationMode.SCHEMA);
			assertThat(registry.require(IsolationMode.SCHEMA)).isSameAs(schema);
		});
	}

	@Test
	@DisplayName("重复隔离模式使上下文失败关闭")
	void shouldRejectDuplicateStrategyModes() {
		IsolationStrategy duplicateRow = mock(IsolationStrategy.class);
		when(duplicateRow.mode()).thenReturn(IsolationMode.ROW);
		this.runner.withBean("duplicateRow", IsolationStrategy.class, () -> duplicateRow).run(context -> {
			assertThat(context).hasFailed();
			assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class);
		});
	}

	@Test
	@DisplayName("显式提供 lxRowIsolationStrategy Bean 时替换默认 ROW")
	void shouldAllowExplicitRowReplacement() {
		IsolationStrategy customRow = mock(IsolationStrategy.class);
		when(customRow.mode()).thenReturn(IsolationMode.ROW);
		this.runner.withBean("lxRowIsolationStrategy", IsolationStrategy.class, () -> customRow)
			.run(context -> {
				assertThat(context).hasNotFailed();
				assertThat(context.getBeansOfType(IsolationStrategy.class)).hasSize(1);
				assertThat(context.getBean(IsolationStrategyRegistry.class).require(IsolationMode.ROW))
					.isSameAs(customRow);
			});
	}
}
