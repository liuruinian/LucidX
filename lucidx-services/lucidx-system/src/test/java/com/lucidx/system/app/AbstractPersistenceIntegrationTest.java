package com.lucidx.system.app;

import com.lucidx.test.support.container.LxPostgresContainer;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 持久化集成测试基类：真实 PostgreSQL + 真实 MyBatis-Plus 拦截器链。
 *
 * <p>独立 schema（{@code lx_system_test}）：同 JVM 里其他容器用例会 {@code flyway.clean()} 整个
 * public schema，共用 schema 会互相删表。</p>
 */
@SpringBootTest(classes = SystemPersistenceTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.flyway.enabled=true",
                "spring.flyway.locations=classpath:db/migration",
                "spring.flyway.schemas=lx_system_test",
                "spring.flyway.create-schemas=true",
                "spring.datasource.hikari.maximum-pool-size=4",
                // 不连真实 Nacos：测试配置由本注解与 DynamicPropertySource 提供
                "spring.cloud.nacos.config.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.cloud.nacos.server-addr=127.0.0.1:1",
                "spring.cloud.nacos.config.import-check.enabled=false",
                "lucidx.tenant.ignore-tables=lx_sys_tenant,lx_sys_resource,lx_sys_role_resource,"
                        + "lx_sys_user_role,lx_sys_tenant_resource,lx_sys_product_package,"
                        + "lx_sys_product_package_resource,lx_sys_dict_type,lx_sys_dict_item,"
                        + "apisix_ak_custom_routes,apisix_openapi_routes"
        })
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractPersistenceIntegrationTest {

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        PostgreSQLContainer<?> postgres = LxPostgresContainer.get();
        registry.add("spring.datasource.url", () -> postgres.getJdbcUrl() + "&currentSchema=lx_system_test");
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
    }
}
