package com.lucidx.system;
import java.sql.SQLException;
import java.util.List;

import javax.sql.DataSource;

import com.zaxxer.hikari.HikariDataSource;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.lucidx.system.adapter.web.OrganizationController;
import com.lucidx.system.app.dto.OrganizationPageQuery;
import com.lucidx.common.logging.metrics.MetricsEndpoint;
import com.lucidx.test.support.health.ServiceHealthContract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    SystemHealthIntegrationTest(OrganizationController organizations, DataSource database, MeterRegistry metrics) {
        this.organizations = organizations;
        this.database = database;
        this.metrics = metrics;
    }

    @Test
    void prometheusIsAuthenticatedAndSeparateFromBusinessTraffic(@Autowired MetricsEndpoint endpoint) throws Exception {
        assertPrivateMetrics(endpoint.port(), "hikaricp_connections_max", "lucidx_audit_pending", "lucidx_policy_snapshots");
    }

    @Test
    void postgresUsesTheConfiguredPoolAndExportsLiveHikariGauges() throws SQLException {
        var pool = database.unwrap(HikariDataSource.class);
        try (var connection = pool.getConnection()) {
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
        return metrics.get(name)
            .tag("pool", "integration-pool")
            .gauge()
            .value();
    }

    @Test
    void productionContextDeniesAuthenticatedUsersWithoutTheRequiredOperation() {
        var authorities = List.of(new SimpleGrantedAuthority("system:role:list"));
        var authentication = UsernamePasswordAuthenticationToken.authenticated("fixture", null, authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);
        try {
            assertThatThrownBy(() -> organizations.page(new OrganizationPageQuery()))
                .isInstanceOf(AccessDeniedException.class);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        postgres(registry);
    }
}
