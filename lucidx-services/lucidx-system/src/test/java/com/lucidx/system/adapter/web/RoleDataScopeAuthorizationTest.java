package com.lucidx.system.adapter.web;

import com.lucidx.system.app.dto.RoleUpdateCmd;
import com.lucidx.system.app.service.OrganizationQueryService;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.service.RoleQueryService;
import com.lucidx.system.app.vo.OrganizationDirectoryVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * 验证真实方法安全代理；SQL 与 JWT 转换不在此替换，另由 PG 集成用例覆盖。
 */
@SpringJUnitConfig(RoleDataScopeAuthorizationTest.Config.class)
class RoleDataScopeAuthorizationTest {
    @Autowired
    RoleController controller;
    @Autowired
    RoleCommandService commands;
    @Autowired
    OrganizationQueryService organizations;

    @BeforeEach
    void before() {
        reset(commands, organizations);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void after() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void directoryRequiresRoleReadAndCannotWriteScopes() {
        grant("system:role:list");
        when(organizations.directory()).thenReturn(new OrganizationDirectoryVO(List.of(), List.of(), List.of()));
        assertThat(controller.scopeOptions().data().posts()).isEmpty();
        assertThatThrownBy(() -> controller.update(new RoleUpdateCmd())).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(commands);
    }

    @Test
    void unrelatedPermissionDoesNotExposeRoleDirectory() {
        grant("system:user:assign-membership");
        assertThatThrownBy(controller::scopeOptions).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(organizations);
    }

    @Test
    void roleUpdatePermissionReachesTheSameCommandContract() {
        grant("system:role:update");
        var cmd = new RoleUpdateCmd();
        cmd.setId(1L);
        cmd.setDataScope("CUSTOM");
        cmd.setRoleName("权限角色");
        cmd.setScopeOrganizationIds(List.of(10L));
        cmd.setScopeDepartmentIds(List.of(11L));
        controller.update(cmd);
        verify(commands).update(cmd);
    }

    private void grant(String authority) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken("test", "N/A", List.of(new SimpleGrantedAuthority(authority))));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableMethodSecurity
    static class Config {
        @Bean
        RoleCommandService commands() {
            return mock(RoleCommandService.class);
        }

        @Bean
        RoleQueryService queries() {
            return mock(RoleQueryService.class);
        }

        @Bean
        OrganizationQueryService organizations() {
            return mock(OrganizationQueryService.class);
        }

        @Bean
        RoleController controller(RoleCommandService commands, RoleQueryService queries, OrganizationQueryService organizations) {
            return new RoleController(commands, queries, organizations);
        }
    }
}
