package com.lucidx.integration;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.integration.autoconfigure.IntegrationAutoConfiguration;
import com.lucidx.common.notify.Channel;
import com.lucidx.common.notify.NotificationDispatcher;
import com.lucidx.common.notify.autoconfigure.NotifyAutoConfiguration;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.extension.fixture.ExtensionHost;
import com.lucidx.integration.adapter.web.IntegrationController;
import com.lucidx.integration.adapter.web.OpenStatusController;
import com.lucidx.integration.app.IntegrationService.Connect;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class IntegrationModuleIntegrationTest {
    private static final List<String> RIGHTS = List.of(
        "system:integration:list", "system:integration:connect", "system:integration:revoke",
        "system:apikey:list", "system:apikey:authorize"
    );

    private static final String PATH = "/open/lucidx/v1/status";

    private final String proof = UUID.randomUUID().toString();

    @Test
    void openRouteChecksGatewayAndActiveKeyGrantEveryTimeAndLeavesHostAuthenticationIntact() {
        var store = mock(ObjectStore.class);
        ExtensionHost.enabled("integration", IntegrationAutoConfiguration.class)
            .withConfiguration(AutoConfigurations.of(NotifyAutoConfiguration.class))
            .withUserConfiguration(HostSecurity.class)
            .withBean(ObjectStore.class, () -> store)
            .withPropertyValues(
                "lucidx.extensions.integration.open=true",
                "lucidx.extensions.integration.edge-token=" + proof,
                "lucidx.extensions.integration.archive=true"
            )
            .run(context -> {
                assertThat(context).hasNotFailed();
                var admin = context.getBean(IntegrationController.class);
                var api = context.getBean(OpenStatusController.class);
                var security = context.getBean(FilterChainProxy.class);
                var db = context.getBean(JdbcTemplate.class);
                insertKeys(db);
                var command = new Connect(9410L, "企业对账", Channel.ARCHIVE);

                assertThatThrownBy(() -> ExtensionHost.as(9100, 91, List.of("system:integration:connect"), () -> admin.connect(command)))
                    .isInstanceOf(AccessDeniedException.class);
                assertThatThrownBy(() -> ExtensionHost.as(9200, 91, RIGHTS, () -> admin.connect(command)))
                    .isInstanceOf(ServiceException.class);
                long grant = ExtensionHost.as(9100, 91, RIGHTS, () -> admin.connect(command).data());
                assertThatThrownBy(() -> ExtensionHost.as(9100, 91, RIGHTS, () -> admin.connect(command)))
                    .isInstanceOf(ServiceException.class);
                assertThat(ExtensionHost.as(9100, 91, RIGHTS, () -> admin.list().data().grants())).hasSize(1);
                assertThat(ExtensionHost.as(9200, 91, RIGHTS, () -> admin.list().data().grants())).isEmpty();
                assertThatThrownBy(() -> ExtensionHost.as(9100, 99, RIGHTS, () -> admin.revoke(grant)))
                    .isInstanceOf(ServiceException.class);

                var dispatcher = context.getBean(NotificationDispatcher.class);
                assertThat(dispatcher.dispatch(10)).isOne();
                verify(store).put(any(), eq("text/plain"), anyLong(), any());
                assertThat(dispatcher.dispatch(10)).isZero();
                assertThat(db.queryForObject("select count(*) from lx_notify_receipt where channel = 'ARCHIVE'", Integer.class))
                    .isEqualTo(1);

                assertThat(call(security, api, request("/system/integration", proof))).isEqualTo(401);
                assertThat(call(security, api, request(PATH, null))).isEqualTo(401);
                assertThat(call(security, api, request(PATH, "invalid"))).isEqualTo(401);
                var duplicate = request(PATH, proof);
                duplicate.addHeader("X-Consumer-Username", "other");
                assertThat(call(security, api, duplicate)).isEqualTo(401);
                var mixed = request(PATH, proof);
                mixed.addHeader("Cookie", "BFF=unused");
                assertThat(call(security, api, mixed)).isEqualTo(401);
                assertThat(call(security, api, request(PATH, proof))).isEqualTo(200);
                assertThat(TenantContextHolder.getOrNull()).isNull();

                db.update("update lx_sys_user set status = 'DISABLED' where id = 91");
                assertThat(call(security, api, request(PATH, proof))).isEqualTo(403);
                db.update("update lx_sys_user set status = 'ACTIVE' where id = 91");
                db.update("update apisix_ak_custom_binds set sync_status = 'FAILED' where id = 9410");
                assertThat(call(security, api, request(PATH, proof))).isEqualTo(403);
                db.update("update apisix_ak_custom_binds set sync_status = 'SYNCED', version = 2 where id = 9410");
                assertThat(call(security, api, request(PATH, proof))).isEqualTo(403);

                ExtensionHost.as(9100, 91, RIGHTS, () -> admin.revoke(grant));
                assertThat(ExtensionHost.as(9100, 91, RIGHTS, () -> admin.list().data().grants())).isEmpty();
                assertThat(call(security, api, request(PATH, proof))).isEqualTo(403);
            });
    }

    private static void insertKeys(JdbcTemplate db) {
        db.update("insert into lx_sys_tenant (id, tenant_code, tenant_name) values (9100, 'org9100', '隔离测试')");
        db.update("""
            insert into lx_sys_user (id, tenant_id, username, password_hash, mobile, email)
            values (91, 9100, 'operator', '!', '+12025550108', 'operator@example.org')
            """);
        db.update("""
            insert into apisix_ak_custom_binds (
              id, tenant_id, customer_code, customer_name, app_key, secret_key, user_id, bind_status, sync_status
            ) values (9410, 9100, 'org9100', 'test', 'bound-consumer', 'AK:disabled', 91, 1, 'SYNCED')
            """);
    }

    private static MockHttpServletRequest request(String path, String token) {
        var request = new MockHttpServletRequest("GET", path);
        request.setServletPath(path);
        request.setSecure(true);
        request.addHeader("X-Consumer-Username", "bound-consumer");
        if (token != null) {
            request.addHeader("X-Lx-Edge-Token", token);
        }
        return request;
    }

    private static int call(FilterChainProxy security, OpenStatusController api, MockHttpServletRequest request) throws Exception {
        var response = new MockHttpServletResponse();
        security.doFilter(request, response, (req, res) -> {
            var actor = SecurityContextHolder.getContext().getAuthentication();
            var result = api.status(actor);
            assertThat(result.data().label()).isEqualTo("企业对账");
        });
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        return response.getStatus();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebSecurity
    static class HostSecurity {
        @Bean
        JdbcTemplate sql(DataSource db) {
            return new JdbcTemplate(db);
        }

        @Bean
        SecurityFilterChain lxSecurityFilterChain(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .build();
        }
    }
}
