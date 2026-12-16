package com.lucidx.common.orm.it;

import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.test.support.container.LxPostgresContainer;
import com.lucidx.test.support.tenant.TenantIsolationTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 租户隔离端到端验证：真实 PostgreSQL + 真实 MyBatis-Plus 拦截器 + 真实 SQL 改写。
 *
 * <p>三条断言直接复用 {@link TenantIsolationTestSupport}——如果这条链路有问题，
 * 生成器产出的每个业务域都会跟着错，所以这里不许 mock（设计 6.4 红线）。</p>
 *
 * <p>Docker 不可用时整类自动跳过（{@code disabledWithoutDocker}），不会阻塞无 Docker 的 CI。</p>
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("ORM 租户隔离（真实 PG）")
class DemoOrderTenantIsolationTest extends TenantIsolationTestSupport {

    /** 不含 tenant_id 的全局表不出现在这里；本表带 tenant_id，因此不进 ignore-tables */
    private static final String CREATE_TABLE = """
            create table if not exists t_demo_order (
                id         bigint       primary key,
                tenant_id  bigint       not null,
                name       varchar(64)  not null,
                created_by varchar(64),
                created_at timestamptz,
                updated_by varchar(64),
                updated_at timestamptz
            )
            """;

    @Autowired
    private DemoOrderMapper demoOrderMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        PostgreSQLContainer<?> postgres = LxPostgresContainer.get();
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> 4);
    }

    @BeforeEach
    void prepareTable() {
        TenantContextHolder.clear();
        jdbcTemplate.execute(CREATE_TABLE);
        jdbcTemplate.execute("truncate table t_demo_order");
    }

    @AfterEach
    void clearTenantContext() {
        TenantContextHolder.clear();
    }

    @Override
    protected void writeAs(LxTenant tenant, long id) {
        TenantContextHolder.runWith(tenant, () -> {
            DemoOrderDO entity = new DemoOrderDO();
            entity.setId(id);
            entity.setName("order-" + id);
            demoOrderMapper.insert(entity);
        });
    }

    @Override
    protected long countVisibleAs(LxTenant tenant) {
        return TenantContextHolder.callWith(tenant, () -> demoOrderMapper.selectCount(null));
    }

    @Override
    protected long countVisiblePlatformWide() {
        return TenantContextHolder.callWith(platformWide, () -> demoOrderMapper.selectCount(null));
    }

    @Override
    protected Long tenantIdOf(long id) {
        return TenantContextHolder.callWith(platformWide, () -> demoOrderMapper.selectTenantIdById(id));
    }

    @Test
    @DisplayName("插入时自动补 tenant_id 并填充审计字段")
    void insertShouldFillTenantAndAuditFields() {
        long id = 930_001L;
        writeAs(tenantA, id);

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "select tenant_id, created_by, created_at from t_demo_order where id = ?", id);

        assertThat(((Number) row.get("tenant_id")).longValue()).isEqualTo(tenantA.tenantId());
        assertThat(row.get("created_by")).isEqualTo(tenantA.tenantCode());
        assertThat(row.get("created_at")).isNotNull();
    }

    @Test
    @DisplayName("deleteById 为物理删除：删除后记录不存在")
    void deleteShouldRemoveRowPhysically() {
        long id = 950_001L;
        writeAs(tenantA, id);

        TenantContextHolder.runWith(tenantA, () -> demoOrderMapper.deleteById(id));

        Long remaining = jdbcTemplate.queryForObject(
                "select count(*) from t_demo_order where id = ?", Long.class, id);
        assertThat(remaining).isZero();
    }

    @Test
    @DisplayName("标注 @TenantIgnore 的 Mapper 方法可以跨租户取数，普通查询仍然被过滤")
    void annotatedMapperMethodShouldIgnoreTenantFilter() {
        writeAs(tenantA, 940_001L);
        writeAs(tenantB, 940_002L);

        long crossTenantCount = TenantContextHolder.callWith(tenantA, () -> demoOrderMapper.countAllCrossTenant());
        long tenantScopedCount = TenantContextHolder.callWith(tenantA, () -> demoOrderMapper.selectCount(null));

        assertThat(crossTenantCount)
                .as("跨租户查询应该看到全部 2 条")
                .isEqualTo(2L);
        assertThat(tenantScopedCount)
                .as("普通查询只能看到本租户 1 条")
                .isEqualTo(1L);
    }
}
