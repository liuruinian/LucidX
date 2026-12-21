package com.lucidx.extension.fixture;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import javax.sql.DataSource;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.spring.MybatisSqlSessionFactoryBean;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditEventSink;
import com.lucidx.common.audit.autoconfigure.AuditAutoConfiguration;
import com.lucidx.common.datascope.autoconfigure.LxDataScopeAutoConfiguration;
import com.lucidx.common.datascope.autoconfigure.LxFieldPermissionAutoConfiguration;
import com.lucidx.common.orm.autoconfigure.LxOrmAutoConfiguration;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopePolicyProvider;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.test.support.container.LxPostgresContainer;

/** 使用真实 PostgreSQL、ORM、方法鉴权、事务与审计切面，仅替换上游身份和审计接收端。 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
@EnableTransactionManagement(proxyTargetClass = true)
public class ExtensionHost {
    public static WebApplicationContextRunner enabled(String name, Class<?> configuration) {
        return new WebApplicationContextRunner()
            .withUserConfiguration(ExtensionHost.class)
            .withConfiguration(AutoConfigurations.of(
                LxOrmAutoConfiguration.class,
                LxDataScopeAutoConfiguration.class,
                LxFieldPermissionAutoConfiguration.class,
                AuditAutoConfiguration.class,
                configuration
            ))
            .withPropertyValues("lucidx.extensions." + name + ".enabled=true");
    }

    public static <T> T as(long tenant, long actor, List<String> permissions, Supplier<T> action) {
        var context = SecurityContextHolder.createEmptyContext();
        var rights = permissions.stream()
            .map(SimpleGrantedAuthority::new)
            .toList();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(Long.toString(actor), null, rights));
        var previous = SecurityContextHolder.getContext();
        try {
            SecurityContextHolder.setContext(context);
            return TenantContextHolder.callWith(LxTenant.of(tenant, "org" + tenant, IsolationMode.ROW, 1L), action);
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    @Bean
    DataSource dataSource() {
        var pg = LxPostgresContainer.get();
        return new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
    }

    @Bean(initMethod = "migrate")
    Flyway flyway(DataSource source) {
        return Flyway.configure()
            .dataSource(source)
            .load();
    }

    @Bean
    DataSourceTransactionManager transactionManager(DataSource source) {
        return new DataSourceTransactionManager(source);
    }

    @Bean
    SqlSessionFactory sqlSessionFactory(DataSource source, MybatisPlusInterceptor interceptor) throws Exception {
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setDataSource(source);
        factory.setPlugins(interceptor);
        return factory.getObject();
    }

    @Bean
    DataScopePolicyProvider policies() {
        return permission -> {
            var tenant = TenantContextHolder.require();
            var identity = SecurityContextHolder.getContext().getAuthentication();
            long user = Long.parseLong(identity.getName());
            boolean granted = identity.getAuthorities().contains(new SimpleGrantedAuthority(permission));
            return new DataScopePolicy(tenant.tenantId(), user, 1L, permission, false, granted, Set.of(), Set.of(), null, null);
        };
    }

    @Bean
    Events events() {
        return new Events();
    }

    public static final class Events implements AuditEventSink {
        public final List<AuditEvent> received = new ArrayList<>();

        public boolean reject;

        @Override
        public void append(AuditEvent event) {
            if (reject) {
                throw new IllegalStateException("模拟审计存储拒绝");
            }
            received.add(event);
        }
    }
}
