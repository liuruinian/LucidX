package com.lucidx.common.orm.it;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.orm.tenant.TenantIgnoreStatements;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.test.support.container.LxPostgresContainer;
import com.lucidx.test.support.tenant.TenantIsolationTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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

	/**
	 * 不含 tenant_id 的全局表不出现在这里；本表带 tenant_id，因此不进 ignore-tables
	 */
	private static final String CREATE_TABLE = """
		create table if not exists t_demo_order (
		\s\s\s\sid         bigint       primary key,
		\s\s\s\stenant_id  bigint       not null,
		\s\s\s\sname       varchar(64)  not null,
		\s\s\s\screated_by varchar(64),
		\s\s\s\screated_at timestamptz,
		\s\s\s\supdated_by varchar(64),
		\s\s\s\supdated_at timestamptz
		)
		""";

	private final DemoOrderMapper demoOrderMapper;

	private final JdbcTemplate jdbcTemplate;

	@Autowired
	DemoOrderTenantIsolationTest(DemoOrderMapper demoOrderMapper, JdbcTemplate jdbcTemplate) {
		this.demoOrderMapper = demoOrderMapper;
		this.jdbcTemplate = jdbcTemplate;
	}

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
		this.jdbcTemplate.execute(CREATE_TABLE);
		this.jdbcTemplate.execute("truncate table t_demo_order");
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
			this.demoOrderMapper.insert(entity);
		});
	}

	@Override
	protected long countVisibleAs(LxTenant tenant) {
		return TenantContextHolder.callWith(tenant, () -> this.demoOrderMapper.selectCount(null));
	}

	@Override
	protected long countVisiblePlatformWide() {
		return TenantContextHolder.callWith(this.platformWide, () -> this.demoOrderMapper.selectCount(null));
	}

	@Override
	protected Long tenantIdOf(long id) {
		return TenantContextHolder.callWith(this.platformWide, () -> this.demoOrderMapper.selectTenantIdById(id));
	}

	@Test
	@DisplayName("插入时自动补 tenant_id 并填充审计字段")
	void insertShouldFillTenantAndAuditFields() {
		long id = 930_001L;
		writeAs(this.tenantA, id);

		Map<String, Object> row = this.jdbcTemplate.queryForMap(
			"select tenant_id, created_by, created_at from t_demo_order where id = ?", id);

		assertThat(((Number) row.get("tenant_id")).longValue()).isEqualTo(this.tenantA.tenantId());
		assertThat(row.get("created_by")).isEqualTo(this.tenantA.tenantCode());
		assertThat(row.get("created_at")).isNotNull();
	}

	@Test
	@DisplayName("显式当前租户字面量允许插入")
	void explicitCurrentTenantLiteralShouldBeAccepted() {
		TenantContextHolder.runWith(this.tenantA,
				() -> this.demoOrderMapper.insertExplicitCurrentTenant(960_001L, "current"));
		assertThat(tenantIdOf(960_001L)).isEqualTo(this.tenantA.tenantId());
	}

	@Test
	@DisplayName("显式其他租户字面量在 SQL 执行前拒绝")
	void explicitForeignTenantLiteralShouldBeRejected() {
		assertThatThrownBy(() -> TenantContextHolder.runWith(this.tenantA,
				() -> this.demoOrderMapper.insertExplicitForeignTenant(960_002L, "foreign")))
				.hasRootCauseInstanceOf(ServiceException.class);
		assertThat(this.jdbcTemplate.queryForObject(
				"select count(*) from t_demo_order where id=?", Long.class, 960_002L)).isZero();
	}

	@Test
	@DisplayName("无法证明安全的参数化租户值失败关闭")
	void parameterizedTenantShouldFailClosed() {
		assertThatThrownBy(() -> TenantContextHolder.runWith(this.tenantA,
				() -> this.demoOrderMapper.insertParameterizedTenant(960_003L, this.tenantA.tenantId(), "param")))
				.hasRootCauseInstanceOf(ServiceException.class);
	}

	@Test
	@DisplayName("deleteById 为物理删除：删除后记录不存在")
	void deleteShouldRemoveRowPhysically() {
		long id = 950_001L;
		writeAs(this.tenantA, id);

		TenantContextHolder.runWith(this.tenantA, () -> this.demoOrderMapper.deleteById(id));

		Long remaining = this.jdbcTemplate.queryForObject(
			"select count(*) from t_demo_order where id = ?", Long.class, id);
		assertThat(remaining).isZero();
	}

	@Test
	@DisplayName("标注 @TenantIgnore 的 Mapper 方法可以跨租户取数，普通查询仍然被过滤")
	void annotatedMapperMethodShouldIgnoreTenantFilter() {
		writeAs(this.tenantA, 940_001L);
		writeAs(this.tenantB, 940_002L);

		long crossTenantCount = TenantContextHolder.callWith(this.tenantA,
				() -> this.demoOrderMapper.countAllCrossTenant());
		long tenantScopedCount = TenantContextHolder.callWith(this.tenantA,
				() -> this.demoOrderMapper.selectCount(null));

		assertThat(crossTenantCount)
			.as("跨租户查询应该看到全部 2 条")
			.isEqualTo(2L);
		assertThat(tenantScopedCount)
			.as("普通查询只能看到本租户 1 条")
			.isEqualTo(1L);
	}

	@Test
	void concurrentReadsUseTheCallingTenantEvenAfterReadingWithAnExemption() throws Exception {
		writeAs(this.tenantA, 941_001L);
		writeAs(this.tenantB, 941_002L);
		try (ThreadPoolExecutor workers = new ThreadPoolExecutor(4, 4, 0L, TimeUnit.SECONDS,
				new ArrayBlockingQueue<>(4), new ThreadPoolExecutor.AbortPolicy())) {
			Callable<Boolean> check = () -> {
				try {
					for (int round = 0; round < 8; round++) {
						assertThat(countVisiblePlatformWide()).isEqualTo(2);
						assertThat(countVisibleAs(this.tenantA)).isOne();
						assertThat(visibleTenant(this.tenantB, 941_001L)).isNull();
						assertThat(visibleTenant(this.tenantA, 941_001L)).isEqualTo(this.tenantA.tenantId());
						assertThat(visibleTenant(this.tenantB, 941_002L)).isEqualTo(this.tenantB.tenantId());
						assertThat(visibleTenant(this.tenantA, 941_002L)).isNull();
					}
					return true;
				}
				finally {
					TenantIgnoreStatements.unbind();
				}
			};
			List<Future<Boolean>> results = workers.invokeAll(
				List.of(check, check, check, check), 30, TimeUnit.SECONDS);
			for (Future<Boolean> result : results) {
				assertThat(result.get(1, TimeUnit.SECONDS)).isTrue();
			}
		}
	}

	private Long visibleTenant(LxTenant tenant, long id) {
		return TenantContextHolder.callWith(tenant, () -> this.demoOrderMapper.selectTenantIdById(id));
	}
}
