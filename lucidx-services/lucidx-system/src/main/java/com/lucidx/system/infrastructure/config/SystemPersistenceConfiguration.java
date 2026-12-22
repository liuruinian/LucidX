package com.lucidx.system.infrastructure.config;

import javax.sql.DataSource;

import com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.orm.tenant.TenantIgnoreStatements;
import com.lucidx.system.infrastructure.mapper.TenantMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.annotation.MapperScan;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

/**
 * 连接池由 Spring Boot DataSourceAutoConfiguration 统一绑定。此处仅定制 MyBatis 工厂和事务。
 *
 * <p>把 {@code @MapperScan} 显式写出来，而不是靠 MyBatis 的自动扫描（它只扫启动类所在包），
 * 是因为服务会随四大域不断长大，显式声明让"哪些包里有 Mapper"有唯一答案。</p>
 */
@Configuration(proxyBeanMethods = false)
@MapperScan("com.lucidx.system.infrastructure.mapper")
public class SystemPersistenceConfiguration {
	@Bean
	SqlSessionFactory sqlSessionFactory(DataSource dataSource,
			MybatisPlusInterceptor mybatisPlusInterceptor,
					ObjectProvider<ConfigurationCustomizer> customizers,
					MetaObjectHandler metaObjectHandler) throws Exception {
		MybatisSqlSessionFactoryBean factory = new MybatisSqlSessionFactoryBean();
		factory.setDataSource(dataSource);
		factory.setTypeAliasesPackage("com.lucidx.system.infrastructure.dataobject");
		MybatisConfiguration configuration = new MybatisConfiguration();
		configuration.setMapUnderscoreToCamelCase(true);
		// 手动创建工厂时也要应用 ORM Starter 的日志脱敏等定制。
		customizers.orderedStream().forEach(customizer -> customizer.customize(configuration));
		factory.setConfiguration(configuration);
		factory.setPlugins(mybatisPlusInterceptor);
		GlobalConfig globalConfig = new GlobalConfig();
		globalConfig.setMetaObjectHandler(metaObjectHandler);
		factory.setGlobalConfig(globalConfig);
		return factory.getObject();
	}

	@Bean
	SqlSessionTemplate sqlSessionTemplate(SqlSessionFactory factory) {
		return new SqlSessionTemplate(factory);
	}

	@Bean
	DataSourceTransactionManager transactionManager(DataSource dataSource) {
		return new DataSourceTransactionManager(dataSource);
	}

	/** 在服务就绪前检查鉴权列权限、全局表配置和结果映射。仅建表未初始化种子时允许空结果。 */
	@Bean
	ApplicationRunner tenantAccessReadiness(TenantMapper tenants) {
		return args -> {
			try {
				tenants.selectAccessByCode(LxConstants.PLATFORM_TENANT_CODE);
			}
			finally {
				TenantIgnoreStatements.unbind();
			}
		};
	}
}
