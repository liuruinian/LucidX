package com.lucidx.system.adapter.web;

import com.lucidx.system.app.dto.OrganizationCreateCmd;
import com.lucidx.system.app.dto.OrganizationPageQuery;
import com.lucidx.system.app.dto.UserMembershipCmd;
import com.lucidx.system.app.service.OrganizationCommandService;
import com.lucidx.system.app.service.OrganizationQueryService;
import com.lucidx.system.app.service.UserMembershipService;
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

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * 使用真实 Spring 方法安全代理验证接口权限，持久化行为另由真实 PG 用例验收。
 */
@SpringJUnitConfig(OrganizationAuthorizationTest.Config.class)
class OrganizationAuthorizationTest {
    @Autowired
    private OrganizationController organizations;
    @Autowired
    private DepartmentController departments;
    @Autowired
    private PostController posts;
    @Autowired
    private UserMembershipController memberships;
    @Autowired
    private OrganizationCommandService commands;
    @Autowired
    private OrganizationQueryService queries;
    @Autowired
    private UserMembershipService membershipService;

    @BeforeEach
    void before() {
        reset(commands, queries, membershipService);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void after() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listPermissionShouldNotAllowOrganizationWrites() {
        grant("system:organization:list");
        assertThatCode(() -> organizations.page(new OrganizationPageQuery())).doesNotThrowAnyException();
        assertThatThrownBy(() -> organizations.create(new OrganizationCreateCmd("HQ", "总部", 0)))
            .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> organizations.delete(1L)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(commands);
    }

    @Test
    void organizationCreatePermissionShouldReachCommandService() {
        grant("system:organization:create");
        var cmd = new OrganizationCreateCmd("HQ", "总部", 0);
        organizations.create(cmd);
        verify(commands).createOrganization(cmd);
    }

    @Test
    void organizationPermissionCannotDeleteDepartmentsOrPosts() {
        grant("system:organization:delete");
        assertThatThrownBy(() -> departments.delete(1L)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> posts.delete(1L)).isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(commands);
    }

    @Test
    void readOptionsShouldUseTheirOwnModulePermissions() {
        grant("system:department:list");
        assertThatCode(() -> departments.organizations()).doesNotThrowAnyException();
        assertThatThrownBy(() -> posts.organizations()).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void userUpdateAloneCannotAssignMembership() {
        grant("system:user:update");
        assertThatThrownBy(() -> memberships.options()).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> memberships.replace(31L, new UserMembershipCmd(null, List.of(), List.of())))
            .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(membershipService);
    }

    @Test
    void membershipPermissionShouldReachSameReadAndWriteContract() {
        grant("system:user:assign-membership");
        var cmd = new UserMembershipCmd(null, List.of(), List.of());
        memberships.options();
        memberships.detail(31L);
        memberships.replace(31L, cmd);
        verify(membershipService).detail(31L);
        verify(membershipService).replace(31L, cmd);
    }

    private void grant(String... permissions) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("test-user", "N/A",
            Arrays.stream(permissions).map(SimpleGrantedAuthority::new).toList()));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableMethodSecurity
    static class Config {
        @Bean
        OrganizationCommandService commands() {
            return mock(OrganizationCommandService.class);
        }

        @Bean
        OrganizationQueryService queries() {
            return mock(OrganizationQueryService.class);
        }

        @Bean
        UserMembershipService memberships() {
            return mock(UserMembershipService.class);
        }

        @Bean
        OrganizationController organizationController(OrganizationCommandService commands, OrganizationQueryService queries) {
            return new OrganizationController(commands, queries);
        }

        @Bean
        DepartmentController departmentController(OrganizationCommandService commands, OrganizationQueryService queries) {
            return new DepartmentController(commands, queries);
        }

        @Bean
        PostController postController(OrganizationCommandService commands, OrganizationQueryService queries) {
            return new PostController(commands, queries);
        }

        @Bean
        UserMembershipController userMembershipController(UserMembershipService memberships, OrganizationQueryService queries) {
            return new UserMembershipController(memberships, queries);
        }
    }
}
