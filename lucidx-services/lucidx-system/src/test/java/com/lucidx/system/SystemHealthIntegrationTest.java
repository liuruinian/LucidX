package com.lucidx.system;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.logging.metrics.MetricsEndpoint;
import com.lucidx.system.adapter.web.OrganizationController;
import com.lucidx.system.app.dto.OrganizationPageQuery;
import com.lucidx.system.domain.gateway.AuditGateway;
import com.lucidx.test.support.health.ServiceHealthContract;
import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.MeterRegistry;
import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@SpringBootTest(classes = LxSystemApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
	properties = {
		"spring.cloud.nacos.config.enabled=false",
		"spring.cloud.nacos.discovery.enabled=false",
		"spring.datasource.hikari.pool-name=integration-pool",
		"spring.datasource.hikari.maximum-pool-size=5",
		"spring.datasource.hikari.minimum-idle=1",
		"spring.datasource.hikari.connection-timeout=3200",
		"spring.datasource.hikari.validation-timeout=1200",
		"spring.datasource.hikari.idle-timeout=61000",
		"spring.datasource.hikari.max-lifetime=295000"
	})
class SystemHealthIntegrationTest extends ServiceHealthContract {
	private final OrganizationController organizations;

	private final DataSource database;

	private final MeterRegistry metrics;

	@Autowired
	SystemHealthIntegrationTest(
		Environment environment,
		OrganizationController organizations,
		DataSource database,
		MeterRegistry metrics
	) {
		super(environment);
		this.organizations = organizations;
		this.database = database;
		this.metrics = metrics;
	}

	@Test
	void prometheusIsAuthenticatedAndSeparateFromBusinessTraffic(@Autowired MetricsEndpoint endpoint) throws Exception {
		assertPrivateMetrics(endpoint.port(), "hikaricp_connections_max", "lucidx_audit_pending",
				"lucidx_policy_snapshots");
	}

	@Test
	void connectorReusesConnectionsWithinBoundedRequestsAndIdleTime(
			@Autowired WebServerApplicationContext context) {
		TomcatWebServer server = (TomcatWebServer) context.getWebServer();
		AbstractHttp11Protocol<?> protocol = (AbstractHttp11Protocol<?>)
			server.getTomcat().getConnector().getProtocolHandler();
		assertThat(protocol.getMaxKeepAliveRequests()).isEqualTo(5000);
		assertThat(protocol.getKeepAliveTimeout()).isEqualTo(30000);
	}

	@Test
	void postgresUsesTheConfiguredPoolAndExportsLiveHikariGauges() throws SQLException {
		HikariDataSource pool = this.database.unwrap(HikariDataSource.class);
		try (Connection connection = pool.getConnection()) {
			assertThat(connection.getSchema()).isEqualTo("lx_health");
			assertThat(pool.getMaximumPoolSize()).isEqualTo(5);
			assertThat(pool.getMinimumIdle()).isOne();
			assertThat(pool.getConnectionTimeout()).isEqualTo(3200);
			assertThat(pool.getValidationTimeout()).isEqualTo(1200);
			assertThat(pool.getIdleTimeout()).isEqualTo(61000);
			assertThat(pool.getMaxLifetime()).isEqualTo(295000);
			assertThat(pool.getPoolName()).isEqualTo("integration-pool");
			assertThat(gauge("hikaricp.connections.max")).isEqualTo(5);
			assertThat(gauge("hikaricp.connections.active")).isGreaterThanOrEqualTo(1);
		}
	}

	private double gauge(String name) {
		return this.metrics.get(name)
			.tag("pool", "integration-pool")
			.gauge()
			.value();
	}

	@Test
	void productionContextDeniesAuthenticatedUsersWithoutTheRequiredOperation() {
		List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("system:role:list"));
		UsernamePasswordAuthenticationToken authentication = UsernamePasswordAuthenticationToken
				.authenticated("fixture", null, authorities);
		SecurityContextHolder.getContext().setAuthentication(authentication);
		try {
			assertThatThrownBy(() -> this.organizations.page(new OrganizationPageQuery()))
				.isInstanceOf(AccessDeniedException.class);
		}
		finally {
			SecurityContextHolder.clearContext();
		}
	}

	@DynamicPropertySource
	static void configure(DynamicPropertyRegistry registry) {
		postgres(registry);
	}

	@Test
	void schedulerProvidesCapacityForAllFiveFixedDelayJobs(@Autowired ThreadPoolTaskScheduler scheduler) {
		assertThat(scheduler.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(5);
	}

	@Test
	void scheduledCollectorDrainsAcrossTicksWhileFourWorkersAreBlocked(
			@Autowired ThreadPoolTaskScheduler scheduler, @Autowired AuditGateway audit,
			@Autowired PlatformTransactionManager transactions, @Autowired JdbcTemplate jdbc) throws Exception {

		// 让另外四个工作线程保持占用。只能由 Spring 实际注册的调度器消费新提交的审计。
		CountDownLatch started = new CountDownLatch(4);
		CountDownLatch release = new CountDownLatch(1);
		List<Future<Boolean>> workers = new ArrayList<>();
		try {
			for (int index = 0; index < 4; index++) {
				workers.add(scheduler.submit(() -> {
					started.countDown();
					return release.await(30, TimeUnit.SECONDS);
				}));
			}
			assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
			double baseline = confirmed();
			new TransactionTemplate(transactions).executeWithoutResult(status -> {
				for (int event = 1; event <= 151; event++) {
					audit.appendOutbox(new AuditEvent(new UUID(27, event).toString(), AuditEvent.Source.SYSTEM,
						1L, AuditEvent.Kind.SERVICE, "scheduler", null, "audit:capacity", "AUDIT_EXPORT",
						null, AuditEvent.Outcome.SUCCESS, Instant.parse("2026-01-01T00:00:00Z"), null, Map.of()));
				}
			});
			await().atMost(Duration.ofSeconds(18)).untilAsserted(() -> {
				assertThat(confirmed() - baseline).isEqualTo(151);
				assertThat(audit.backlog()).isEqualTo(new AuditGateway.Backlog(0, 0));
			});
			assertThat(jdbc.queryForObject("""
				select count(*) from lx_sys_audit_event e join lx_sys_audit_receipt r using(event_id)
				where e.operation='audit:capacity'
				""", Long.class)).isEqualTo(151L);
		}
		finally {
			release.countDown();
			for (Future<Boolean> worker : workers) {
				assertThat(worker.get(5, TimeUnit.SECONDS)).isTrue();
			}
		}
	}

	private double confirmed() {
		return this.metrics.get("lucidx.audit.confirmed").tag("source", "SYSTEM").functionCounter().count();
	}
}
