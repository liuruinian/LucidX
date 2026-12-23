package com.lucidx.system.adapter.web;

import java.util.List;

import com.lucidx.common.web.exception.GlobalExceptionHandler;
import com.lucidx.common.web.filter.XssFilter;
import com.lucidx.common.web.property.LxWebProperties;
import com.lucidx.system.app.service.OidcBindingService;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.service.UserExportService;
import com.lucidx.system.app.service.UserFieldService;
import com.lucidx.system.app.service.UserQueryService;
import com.lucidx.system.app.vo.UserPageVO;
import com.lucidx.system.app.vo.UserRolesVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.aop.framework.ProxyFactory;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserLookupWebTest {

	private final UserQueryService queries = mock(UserQueryService.class);
	private final UserExportService exports = mock(UserExportService.class);
	private final OidcBindingService bindings = mock(OidcBindingService.class);
	private final UserController controller = new UserController(mock(UserCommandService.class),
			this.queries, mock(UserFieldService.class), this.exports, this.bindings);

	@ParameterizedTest
	@ValueSource(strings = {"研发 A&B+C", "A&amp;B", "O'Neil", "A<1>\"组\""})
	void pageAndExportMatchTheSameStoredTextWithRequestEscaping(String keyword) throws Exception {
		MockMvc mvc = withFilter();
		when(this.queries.managementPage(any())).thenReturn(new UserPageVO(List.of(), 0, 1, 10, false, 0L, null));
		mvc.perform(get("/system/user/page").param("keyword", keyword)).andExpect(status().isOk());
		mvc.perform(get("/system/user/export").param("keyword", keyword)).andExpect(status().isOk());

		verify(this.queries).managementPage(argThat(query -> keyword.equals(query.getKeyword())));
		verify(this.exports).export(keyword, null, null);
	}

	@ParameterizedTest
	@ValueSource(strings = {"A&B", "A&amp;B"})
	void unbindPreservesTheExactSubjectAndIssuer(String subject) throws Exception {
		String issuer = "https://identity.example.org/a&b";
		withFilter().perform(delete("/system/user/42/oidc-bindings")
			.param("issuer", issuer).param("subject", subject)).andExpect(status().isOk());
		verify(this.bindings).unbind(42L, issuer, subject);
	}

	@Test
	void roleBindingsRequireBothUserAndRoleReadPermissions() {
		ProxyFactory factory = new ProxyFactory(this.controller);
		factory.addAdvisor(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
		UserController secured = (UserController) factory.getProxy();
		try {
			for (String only : List.of("system:user:list", "system:role:list", "system:user:update")) {
				grant(only);
				assertThatThrownBy(() -> secured.roleBindings(42L)).isInstanceOf(AccessDeniedException.class);
			}
			verifyNoInteractions(this.queries);
			grant("system:user:list", "system:role:list");
			UserRolesVO expected = new UserRolesVO(42L, true, List.of());
			when(this.queries.roleBindings(42L)).thenReturn(expected);
			assertThat(secured.roleBindings(42L).data()).isEqualTo(expected);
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
	void unbindWithoutTheFilterDoesNotDecodeAnEntityInTheStoredIdentity() throws Exception {
		String issuer = "https://identity.example.org";
		MockMvcBuilders.standaloneSetup(this.controller).build()
			.perform(delete("/system/user/42/oidc-bindings").param("issuer", issuer).param("subject", "A&amp;B"))
			.andExpect(status().isOk());
		verify(this.bindings).unbind(42L, issuer, "A&amp;B");
	}

	@Test
	void unbindRejectsAmbiguousSubjectsBeforeMatchingAnIdentity() throws Exception {
		withFilter().perform(delete("/system/user/42/oidc-bindings")
			.param("issuer", "https://identity.example.org").param("subject", "a", "b"))
			.andExpect(jsonPath("$.code").value(1001));
		verifyNoInteractions(this.bindings);
	}

	private MockMvc withFilter() {
		return MockMvcBuilders.standaloneSetup(this.controller)
			.setControllerAdvice(new GlobalExceptionHandler())
			.addFilters(new XssFilter(new LxWebProperties.Xss())).build();
	}
}
