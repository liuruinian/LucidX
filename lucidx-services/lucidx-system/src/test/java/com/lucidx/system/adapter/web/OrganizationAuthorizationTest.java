package com.lucidx.system.adapter.web;

import java.util.Arrays;
import java.util.List;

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

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 使用真实 Spring 方法安全代理验证接口权限，持久化行为另由真实 PG 用例验收。
 */
@SpringJUnitConfig(OrganizationAuthorizationTest.Config.class)
class OrganizationAuthorizationTest {
	private final OrganizationController organizations;
	private final DepartmentController departments;
	private final PostController posts;
	private final UserMembershipController memberships;
	private final OrganizationCommandService commands;
	private final OrganizationQueryService queries;
	private final UserMembershipService membershipService;

	@Autowired
	OrganizationAuthorizationTest(
		OrganizationController organizations,
		DepartmentController departments,
		PostController posts,
		UserMembershipController memberships,
		OrganizationCommandService commands,
		OrganizationQueryService queries,
		UserMembershipService membershipService
	) {
		this.organizations = organizations;
		this.departments = departments;
		this.posts = posts;
		this.memberships = memberships;
		this.commands = commands;
		this.queries = queries;
		this.membershipService = membershipService;
	}

	@BeforeEach
	void before() {
		reset(this.commands, this.queries, this.membershipService);
		SecurityContextHolder.clearContext();
	}

	@AfterEach
	void after() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void listPermissionShouldNotAllowOrganizationWrites() {
		grant("system:organization:list");
		assertThatCode(() -> this.organizations.page(new OrganizationPageQuery())).doesNotThrowAnyException();
		assertThatThrownBy(() -> this.organizations.create(new OrganizationCreateCmd("HQ", "总部", 0)))
			.isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> this.organizations.delete(1L)).isInstanceOf(AccessDeniedException.class);
		verifyNoInteractions(this.commands);
	}

	@Test
	void organizationCreatePermissionShouldReachCommandService() {
		grant("system:organization:create");
		OrganizationCreateCmd cmd = new OrganizationCreateCmd("HQ", "总部", 0);
		this.organizations.create(cmd);
		verify(this.commands).createOrganization(cmd);
	}

	@Test
	void organizationPermissionCannotDeleteDepartmentsOrPosts() {
		grant("system:organization:delete");
		assertThatThrownBy(() -> this.departments.delete(1L)).isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> this.posts.delete(1L)).isInstanceOf(AccessDeniedException.class);
		verifyNoInteractions(this.commands);
	}

	@Test
	void readOptionsShouldUseTheirOwnModulePermissions() {
		grant("system:department:list");
		assertThatCode(() -> this.departments.organizations()).doesNotThrowAnyException();
		assertThatThrownBy(() -> this.posts.organizations()).isInstanceOf(AccessDeniedException.class);
	}

	@Test
	void userUpdateAloneCannotAssignMembership() {
		grant("system:user:update");
		assertThatThrownBy(() -> this.memberships.options()).isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> this.memberships.replace(31L, new UserMembershipCmd(null, List.of(), List.of())))
			.isInstanceOf(AccessDeniedException.class);
		verifyNoInteractions(this.membershipService);
	}

	@Test
	void membershipPermissionShouldReachSameReadAndWriteContract() {
		grant("system:user:assign-membership");
		UserMembershipCmd cmd = new UserMembershipCmd(null, List.of(), List.of());
		this.memberships.options();
		this.memberships.detail(31L);
		this.memberships.replace(31L, cmd);
		verify(this.membershipService).detail(31L);
		verify(this.membershipService).replace(31L, cmd);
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
		OrganizationController organizationController(OrganizationCommandService commands,
				OrganizationQueryService queries) {
			return new OrganizationController(commands, queries);
		}

		@Bean
		DepartmentController departmentController(OrganizationCommandService commands,
				OrganizationQueryService queries) {
			return new DepartmentController(commands, queries);
		}

		@Bean
		PostController postController(OrganizationCommandService commands, OrganizationQueryService queries) {
			return new PostController(commands, queries);
		}

		@Bean
		UserMembershipController userMembershipController(UserMembershipService memberships,
				OrganizationQueryService queries) {
			return new UserMembershipController(memberships, queries);
		}
	}
}
