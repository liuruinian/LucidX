package com.lucidx.test.support.container;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * 需要真实 PostgreSQL 的集成测试基类。
 *
 * <p>用法：业务模块的测试类继承本类，即可自动获得一个共享的 PG 容器数据源；不需要在模块里
 * 再抄一遍 {@code @DynamicPropertySource}。</p>
 *
 * <p>注意：Spring 的 {@code @DynamicPropertySource} 只认静态方法，且会沿测试类层级查找，
 * 所以这里必须是 static 且不带参数。</p>
 */
@SpringBootTest
public abstract class AbstractLxPostgresTest {

    @DynamicPropertySource
    static void lxPostgresDataSource(DynamicPropertyRegistry registry) {
        PostgreSQLContainer<?> postgres = LxPostgresContainer.get();
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        // 测试并发度有限，池子开小一点，避免多个 Spring 上下文把连接数吃满
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> 4);
        registry.add("spring.datasource.hikari.minimum-idle", () -> 1);
        // 迁移测试需要能清理库，生产环境默认是禁止的
        registry.add("spring.flyway.clean-disabled", () -> false);
    }
}
