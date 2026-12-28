package com.lucidx.common.orm.autoconfigure;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.InnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.lucidx.common.orm.handler.LxAuditorProvider;
import com.lucidx.common.orm.handler.LxMetaObjectHandler;
import com.lucidx.common.orm.property.LxOrmProperties;
import com.lucidx.common.orm.property.LxTenantProperties;
import com.lucidx.common.orm.strategy.RowIsolationStrategy;
import com.lucidx.common.orm.tenant.LxTenantIgnoreInnerInterceptor;
import com.lucidx.common.orm.tenant.LxTenantLineHandler;
import com.lucidx.common.orm.tenant.LxTenantLineInterceptor;
import com.lucidx.common.tenant.IsolationStrategy;
import com.lucidx.common.tenant.IsolationStrategyRegistry;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * orm starter 自动装配。
 *
 * <p><b>拦截器顺序固定为「租户 → 分页」</b>：先给 SQL 补上 {@code tenant_id} 条件，
 * 再由分页改写 count 语句。反过来会得到 {@code count(*)} 里没有租户条件的分页总数——
 * 列表只显示本租户数据，总数却是全平台的，前端分页页数直接错乱。</p>
 */
@AutoConfiguration
@ConditionalOnClass({MybatisPlusInterceptor.class, DataSource.class})
@ConditionalOnProperty(prefix = "lucidx.orm", name = "enabled", matchIfMissing = true)
@EnableConfigurationProperties({LxOrmProperties.class, LxTenantProperties.class})
public class LxOrmAutoConfiguration {

	@Bean
	@ConditionalOnMissingBean(name = "lxSensitiveSqlLoggingCustomizer")
	public com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer lxSensitiveSqlLoggingCustomizer() {
		return configuration -> configuration.setLogImpl(com.lucidx.common.orm.logging.SensitiveSqlLog.class);
	}

	@Bean
	@ConditionalOnMissingBean
	public TenantLineHandler lxTenantLineHandler(LxTenantProperties properties) {
		return new LxTenantLineHandler(properties);
	}

	@Bean
	@ConditionalOnMissingBean(name = "lxRowIsolationStrategy")
	public IsolationStrategy lxRowIsolationStrategy() {
		return new RowIsolationStrategy();
	}

	@Bean
	@ConditionalOnMissingBean
	public IsolationStrategyRegistry lxIsolationStrategyRegistry(
			ObjectProvider<IsolationStrategy> strategies) {
		return new IsolationStrategyRegistry(strategies.orderedStream().toList());
	}

	@Bean
	@ConditionalOnMissingBean
	public Clock lxClock() {
		return Clock.systemDefaultZone();
	}

	@Bean
	@ConditionalOnMissingBean
	public LxAuditorProvider lxAuditorProvider() {
		// 默认把「谁在操作」落到租户上下文：超管代入时是真实操作者，普通租户下是租户编码
		return () -> {
			LxTenant tenant = TenantContextHolder.getOrNull();
			if (tenant == null) {
				return null;
			}
			return tenant.actingBy() != null ? tenant.actingBy() : tenant.tenantCode();
		};
	}

	@Bean
	@ConditionalOnMissingBean
	public MetaObjectHandler lxMetaObjectHandler(Clock clock, LxAuditorProvider auditorProvider) {
		return new LxMetaObjectHandler(clock, auditorProvider);
	}

	@Bean
	@ConditionalOnMissingBean
	public MybatisPlusInterceptor lxMybatisPlusInterceptor(TenantLineHandler tenantLineHandler,
			LxOrmProperties properties,
					ObjectProvider<InnerInterceptor> extensions) {
		MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
		List<InnerInterceptor> innerInterceptors = new ArrayList<>(3);
		// 三段顺序都不能变：
		// 1) 先记录当前 statement（决定是否豁免租户过滤）
		// 2) 再拼租户条件
		// 3) 最后做分页改写，否则 count(*) 会绕过租户条件
		innerInterceptors.add(new LxTenantIgnoreInnerInterceptor());
		innerInterceptors.add(tenantLineHandler.getClass() == LxTenantLineHandler.class
			? new LxTenantLineInterceptor((LxTenantLineHandler) tenantLineHandler)
			: new TenantLineInnerInterceptor(tenantLineHandler));
		// 数据权限等消费者扩展固定在租户之后、分页之前，不引入 Starter 相互依赖。
		extensions.orderedStream().forEach(innerInterceptors::add);
		if (properties.isPaginationEnabled()) {
			innerInterceptors.add(new PaginationInnerInterceptor(DbType.POSTGRE_SQL));
		}
		innerInterceptors.forEach(interceptor::addInnerInterceptor);
		return interceptor;
	}
}
