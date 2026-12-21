// lucidx-codegen:v1 system:asset
package com.lucidx.system.adapter.web;

import java.util.List;

import com.lucidx.system.app.dto.AssetPageQuery;
import com.lucidx.system.app.dto.AssetSaveCmd;
import com.lucidx.system.app.service.AssetCommandService;
import com.lucidx.system.app.service.AssetQueryService;
import org.junit.jupiter.api.AfterEach;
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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringJUnitConfig(AssetAuthorizationTest.Config.class)
class AssetAuthorizationTest {
	private final AssetController controller;

	private final AssetCommandService commands;

	private final AssetQueryService queries;

	@Autowired
	AssetAuthorizationTest(AssetController controller,
			AssetCommandService commands, AssetQueryService queries) {
		this.controller = controller;
		this.commands = commands;
		this.queries = queries;
	}

	@AfterEach
	void clear() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void onlyAnExplicitOperationAuthorityCanReachItsService() {
		var query = new AssetPageQuery();
		var command = new AssetSaveCmd();
		as("system:asset:delete");
		assertThatThrownBy(() -> this.controller.page(query)).isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> this.controller.detail(1L)).isInstanceOf(AccessDeniedException.class);

		as("system:asset:list");
		this.controller.page(query);
		this.controller.detail(1L);
		verify(this.queries).page(query);
		verify(this.queries).detail(1L);
		assertThatThrownBy(() -> this.controller.create(command)).isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> this.controller.update(1L, command)).isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> this.controller.delete(1L)).isInstanceOf(AccessDeniedException.class);
		verifyNoInteractions(this.commands);

		as("system:asset:create");
		this.controller.create(command);
		verify(this.commands).create(command);
		as("system:asset:update");
		this.controller.update(1L, command);
		verify(this.commands).update(1L, command);
		as("system:asset:delete");
		this.controller.delete(1L);
		verify(this.commands).delete(1L);
	}

	private void as(String permission) {
		var authorities = List.of(new SimpleGrantedAuthority(permission));
		var principal = UsernamePasswordAuthenticationToken.authenticated("tester", null, authorities);
		SecurityContextHolder.getContext().setAuthentication(principal);
	}

	@Configuration(proxyBeanMethods = false)
	@EnableMethodSecurity
	static class Config {
		@Bean
		AssetCommandService commands() {
			return mock(AssetCommandService.class);
		}

		@Bean
		AssetQueryService queries() {
			return mock(AssetQueryService.class);
		}

		@Bean
		AssetController controller(AssetCommandService commands, AssetQueryService queries) {
			return new AssetController(commands, queries);
		}
	}
}
