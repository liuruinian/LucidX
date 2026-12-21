package com.lucidx.system;

import java.util.List;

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
import com.lucidx.test.support.health.ServiceHealthContract;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(classes = LxSystemApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.cloud.nacos.config.enabled=false", "spring.cloud.nacos.discovery.enabled=false"})
class SystemHealthIntegrationTest extends ServiceHealthContract {
    private final OrganizationController organizations;

    @Autowired
    SystemHealthIntegrationTest(OrganizationController organizations) {
        this.organizations = organizations;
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
