package com.lucidx.system.adapter.web;

import java.util.List;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import com.lucidx.system.app.dto.RoleResourceCmd;
import com.lucidx.system.app.dto.RoleUpdateCmd;
import com.lucidx.system.app.service.OrganizationQueryService;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.service.RoleQueryService;
import com.lucidx.system.app.vo.OrganizationDirectoryVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 验证真实方法安全代理；SQL 与 JWT 转换不在此替换，另由 PG 集成用例覆盖。
 */
@SpringJUnitConfig(RoleDataScopeAuthorizationTest.Config.class)
class RoleDataScopeAuthorizationTest {
	private final RoleController controller;
	private final RoleCommandService commands;
	private final OrganizationQueryService organizations;

	@Autowired
	RoleDataScopeAuthorizationTest(
		RoleController controller,
		RoleCommandService commands,
		OrganizationQueryService organizations
	) {
		this.controller = controller;
		this.commands = commands;
		this.organizations = organizations;
	}

	@BeforeEach
	void before() {
		reset(this.commands, this.organizations);
		SecurityContextHolder.clearContext();
	}

	@AfterEach
	void after() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void directoryRequiresRoleReadAndCannotWriteScopes() {
		grant("system:role:list");
		when(this.organizations.directory()).thenReturn(new OrganizationDirectoryVO(List.of(), List.of(), List.of()));
		assertThat(this.controller.scopeOptions().data().posts()).isEmpty();
		assertThatThrownBy(() -> this.controller.update(new RoleUpdateCmd())).isInstanceOf(AccessDeniedException.class);
		verifyNoInteractions(this.commands);
	}

	@Test
	void unrelatedPermissionDoesNotExposeRoleDirectory() {
		grant("system:user:assign-membership");
		assertThatThrownBy(this.controller::scopeOptions).isInstanceOf(AccessDeniedException.class);
		verifyNoInteractions(this.organizations);
	}

	@Test
	void authorizationPayloadDistinguishesLegacySubtreesFromExactSnapshots() {
		JsonMapper mapper = JsonMapper.builder().build();
		try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
			Validator validator = factory.getValidator();
			RoleResourceCmd legacy = mapper.readValue("""
				{"resourceIds":["1200"]}
				""", RoleResourceCmd.class);
			RoleResourceCmd exact = mapper.readValue("""
				{"targetResourceIds":["1200"],"expectedResourceIds":[]}
				""", RoleResourceCmd.class);
			assertThat(validator.validate(legacy)).isEmpty();
			assertThat(validator.validate(exact)).isEmpty();
			assertThat(exact.getResourceIds()).isNull();
			grant("system:role:assign");
			this.controller.assignResources(10L, legacy);
			this.controller.assignResources(10L, exact);
			this.controller.previewResources(10L, exact);
			verify(this.commands).assignResources(10L, List.of(1200L));
			verify(this.commands).assignSnapshot(10L, List.of(1200L), List.of());
			verify(this.commands).previewSnapshot(10L, List.of(1200L), List.of());
		}
	}

	@Test
	void authorizationPayloadRejectsAmbiguousOrIncompleteChanges() {
		JsonMapper mapper = JsonMapper.builder().build();
		try (ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
			for (String body : List.of("{}", "{\"expectedResourceIds\":[]}", "{\"targetResourceIds\":[]}",
					"{\"resourceIds\":[1],\"expectedResourceIds\":[]}",
					"{\"resourceIds\":[1],\"targetResourceIds\":[],\"expectedResourceIds\":[]}",
					"{\"targetResourceIds\":[null],\"expectedResourceIds\":[]}",
					"{\"resourceIds\":[0]}")) {
				RoleResourceCmd cmd = mapper.readValue(body, RoleResourceCmd.class);
				assertThat(factory.getValidator().validate(cmd)).as(body).isNotEmpty();
			}
		}
	}

	@Test
	void grantViewRequiresRoleAssignmentPermission() {
		grant("system:role:list");
		assertThatThrownBy(() -> this.controller.grantView(1L))
			.isInstanceOf(AccessDeniedException.class);
	}

	@Test
	void roleUpdatePermissionReachesTheSameCommandContract() {
		grant("system:role:update");
		RoleUpdateCmd cmd = new RoleUpdateCmd();
		cmd.setId(1L);
		cmd.setDataScope("CUSTOM");
		cmd.setRoleName("权限角色");
		cmd.setScopeOrganizationIds(List.of(10L));
		cmd.setScopeDepartmentIds(List.of(11L));
		this.controller.update(cmd);
		verify(this.commands).update(cmd);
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
		RoleController controller(RoleCommandService commands, RoleQueryService queries,
				OrganizationQueryService organizations) {
			return new RoleController(commands, queries, organizations);
		}
	}
}
