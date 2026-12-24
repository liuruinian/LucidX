package com.lucidx.system.adapter.web;

import java.util.List;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.AuditPageQuery;
import com.lucidx.system.app.service.AuditArchiveService;
import com.lucidx.system.app.service.AuditService;
import com.lucidx.system.app.vo.AuditWindowVO;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitConfig(AuditWindowWebTest.Config.class)
class AuditWindowWebTest {
	private final AuditController controller;

	private final AuditService service;

	@Autowired
	AuditWindowWebTest(AuditController controller, AuditService service) {
		this.controller = controller;
		this.service = service;
	}

	@AfterEach
	void cleanup() {
		SecurityContextHolder.clearContext();
		reset(this.service);
	}

	@Test
	void legacyPageAndCursorRequestsShareTheRegisteredReadRoute() throws Exception {
		grant("system:audit:list");
		MockMvc mvc = MockMvcBuilders.standaloneSetup(this.controller).build();
		when(this.service.window(any())).thenReturn(new AuditWindowVO(List.of(), "next"));
		when(this.service.page(any())).thenReturn(PageResult.of(List.of(), 0, 1, 10));

		mvc.perform(get("/system/audit/page").param("mode", "cursor"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.nextCursor").value("next"));
		mvc.perform(get("/system/audit/page"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.pageNum").value(1));
	}

	@Test
	void exportPermissionCannotReadTheCursorOrPage() {
		grant("system:audit:export");

		assertThatThrownBy(() -> this.controller.window(new AuditPageQuery()))
			.isInstanceOf(AccessDeniedException.class);
		assertThatThrownBy(() -> this.controller.page(new AuditPageQuery())).isInstanceOf(AccessDeniedException.class);
		verifyNoInteractions(this.service);
	}

	private void grant(String permission) {
		List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(permission));
		SecurityContextHolder.getContext().setAuthentication(
			new UsernamePasswordAuthenticationToken("test", null, authorities));
	}

	@Configuration(proxyBeanMethods = false)
	@EnableMethodSecurity
	static class Config {
		@Bean
		AuditService auditService() {
			return mock(AuditService.class);
		}

		@Bean
		AuditArchiveService auditArchiveService() {
			return mock(AuditArchiveService.class);
		}

		@Bean
		AuditController controller(AuditService service, AuditArchiveService archiveService) {
			return new AuditController(service, archiveService);
		}
	}
}
