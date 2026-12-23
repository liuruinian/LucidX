package com.lucidx.system.adapter.web;

import java.util.List;
import java.util.Optional;

import com.lucidx.common.dto.PageResult;
import com.lucidx.common.web.exception.GlobalExceptionHandler;
import com.lucidx.common.web.filter.XssFilter;
import com.lucidx.common.web.property.LxWebProperties;
import com.lucidx.system.app.service.TenantCommandService;
import com.lucidx.system.app.service.TenantQueryService;
import com.lucidx.system.app.vo.TenantDeletionVO;
import org.junit.jupiter.api.Test;

import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationManagerBeforeMethodInterceptor;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantWebTest {
	private final TenantCommandService commands = mock(TenantCommandService.class);
	private final TenantQueryService queries = mock(TenantQueryService.class);
	private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
		new TenantController(this.commands, this.queries, Optional.empty()))
		.setControllerAdvice(new GlobalExceptionHandler())
		.addFilters(new XssFilter(new LxWebProperties.Xss())).build();

	@Test
	void deletionPreflightRequiresBothListAndDeletePermissions() {
		ProxyFactory factory = new ProxyFactory(new TenantController(this.commands, this.queries, Optional.empty()));
		factory.addAdvisor(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
		TenantController secured = (TenantController) factory.getProxy();
		try {
			for (String only : List.of("system:tenant:list", "system:tenant:delete", "system:tenant:update")) {
				grant(only);
				assertThatThrownBy(() -> secured.deletion(42L)).isInstanceOf(AccessDeniedException.class);
			}
			verifyNoInteractions(this.queries);
			grant("system:tenant:list", "system:tenant:delete");
			TenantDeletionVO response = new TenantDeletionVO(42L, "acme", "企业", "revision", List.of("角色"));
			when(this.queries.deletion(42L)).thenReturn(response);
			assertThat(secured.deletion(42L).data()).isEqualTo(response);
			verifyNoInteractions(this.commands);
		}
		finally {
			SecurityContextHolder.clearContext();
		}
	}

	private static void grant(String... permissions) {
		SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
			"operator", null, AuthorityUtils.createAuthorityList(permissions)));
	}

	@Test
	void deletionRouteForwardsTheSelectedIdAndCheckedRevision() throws Exception {
		this.mvc.perform(delete("/system/tenant/42").param("expectedRevision", "2026-03-20T21:00:00Z/8"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
		verify(this.commands).delete(42L, "2026-03-20T21:00:00Z/8");
	}

	@Test
	void changeStatusUsesPathIdWhenBrowserSuppliesOnlyTheStatus() throws Exception {
		this.mvc.perform(put("/system/tenant/42/status").contentType(MediaType.APPLICATION_JSON)
			.content("{\"status\":\"DISABLED\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0));
		verify(this.commands).changeStatus(argThat(cmd -> cmd.getId() == 42L && "DISABLED".equals(cmd.getStatus())));
	}

	@Test
	void changeStatusCannotSwitchTargetsAndRejectsInvalidValues() throws Exception {
		this.mvc.perform(put("/system/tenant/42/status").contentType(MediaType.APPLICATION_JSON)
			.content("{\"id\":17,\"status\":\"ACTIVE\"}")).andExpect(status().isOk());
		verify(this.commands).changeStatus(argThat(cmd -> cmd.getId() == 42L && "ACTIVE".equals(cmd.getStatus())));
		this.mvc.perform(put("/system/tenant/42/status").contentType(MediaType.APPLICATION_JSON)
			.content("{\"status\":\"UNKNOWN\"}")).andExpect(status().isBadRequest());
	}

	@Test
	void pageRestoresExactlyOneLayerOfTextAndReportsDisabledProvisioning() throws Exception {
		when(this.queries.page(any())).thenReturn(PageResult.of(List.of(), 0, 1, 10));
		this.mvc.perform(get("/system/tenant/page").param("keyword", "研发 A&B 和 &amp;"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.provisioningEnabled").value(false));
		verify(this.queries).page(argThat(query -> "研发 A&B 和 &amp;".equals(query.getKeyword())));
	}

	@Test
	void pageRejectsUnknownStatusInsteadOfReturningAnEmptyResult() throws Exception {
		this.mvc.perform(get("/system/tenant/page").param("status", "UNKNOWN"))
			.andExpect(status().isBadRequest());
		verifyNoInteractions(this.queries);
	}
}
