package com.lucidx.test.support.container;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 容器连通性冒烟测试。
 *
 * <p>默认不跑：需要本机 Docker，CI 的 backend job 也不一定挂载了 docker.sock。
 * 需要验证时显式开启：{@code mvn verify -Dlucidx.testcontainers=true}。</p>
 *
 * <p>顺便断言中文写入/读出无误——数据库编码问题在 pgjdbc 下同样会静默变成问号。</p>
 */
@EnabledIfSystemProperty(named = "lucidx.testcontainers", matches = "true")
@DisplayName("Testcontainers PostgreSQL 冒烟")
class LxPostgresContainerTest {

    @Test
    @DisplayName("容器可启动、可执行 DDL/DML，且中文往返无损坏")
    void shouldRunSqlAndKeepChineseIntact() throws Exception {
        try (Connection connection = DriverManager.getConnection(
                LxPostgresContainer.jdbcUrl(), LxPostgresContainer.username(), LxPostgresContainer.password());
             Statement statement = connection.createStatement()) {

            statement.execute("drop table if exists t_lx_smoke");
            statement.execute("create table t_lx_smoke(id bigint primary key, name varchar(64) not null)");
            statement.execute("insert into t_lx_smoke(id, name) values (1, '多租户中文校验')");

            try (ResultSet resultSet = statement.executeQuery("select name from t_lx_smoke where id = 1")) {
                assertThat(resultSet.next()).isTrue();
                assertThat(resultSet.getString(1)).isEqualTo("多租户中文校验");
            }
        }
    }
}
