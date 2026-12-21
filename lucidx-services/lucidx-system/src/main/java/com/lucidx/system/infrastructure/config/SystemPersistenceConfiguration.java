package com.lucidx.system.infrastructure.config;

import com.baomidou.mybatisplus.autoconfigure.ConfigurationCustomizer;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionTemplate;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import javax.sql.DataSource;

/**
 * 持久化装配：Mapper 扫描入口。
 *
 * <p>把 {@code @MapperScan} 显式写出来，而不是靠 MyBatis 的自动扫描（它只扫启动类所在包），
 * 是因为服务会随四大域不断长大，显式声明让"哪些包里有 Mapper"有唯一答案。</p>
 */
@Configuration(proxyBeanMethods = false)
@MapperScan("com.lucidx.system.infrastructure.mapper")
public class SystemPersistenceConfiguration {

    @Bean
    DataSource dataSource(
        @Value("${spring.datasource.url}") String url,
        @Value("${spring.datasource.username}") String username,
        @Value("${spring.datasource.password}") String password,
        @Value("${spring.datasource.driver-class-name:org.postgresql.Driver}") String driver,
        @Value("${spring.datasource.hikari.schema:}") String schema) {
        DataSource dataSource = DataSourceBuilder.create().driverClassName(driver).url(url)
            .username(username).password(password).build();
        if (dataSource instanceof HikariDataSource hikari && schema != null && !schema.isBlank()) {
            hikari.setSchema(schema);
        }
        return dataSource;
    }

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
}
