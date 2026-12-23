package com.lucidx.system.adapter.web;

import java.util.List;

import com.lucidx.common.dto.PageResult;
import com.lucidx.common.web.exception.GlobalExceptionHandler;
import com.lucidx.common.web.filter.XssFilter;
import com.lucidx.common.web.property.LxWebProperties;
import com.lucidx.system.app.service.ProductPackageCommandService;
import com.lucidx.system.app.service.ProductPackageQueryService;
import com.lucidx.system.app.vo.PackageSubscriberVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.aop.framework.ProxyFactory;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authorization.method.AuthorizationManagerBeforeMethodInterceptor;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductPackageWebTest {

	private final ProductPackageCommandService commands = mock(ProductPackageCommandService.class);
	private final ProductPackageQueryService queries = mock(ProductPackageQueryService.class);
	private final MockMvc mvc;

	ProductPackageWebTest() {
		ProxyFactory factory = new ProxyFactory(new ProductPackageController(this.commands, this.queries));
		factory.addAdvisor(AuthorizationManagerBeforeMethodInterceptor.preAuthorize());
		this.mvc = MockMvcBuilders.standaloneSetup(factory.getProxy())
			.setControllerAdvice(new GlobalExceptionHandler())
			.addFilters(new XssFilter(new LxWebProperties.Xss())).build();
	}

	private static void grant(String... permissions) {
		SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
			"operator", null, AuthorityUtils.createAuthorityList(permissions)));
	}

	@AfterEach
	void clear() {
		SecurityContextHolder.clearContext();
	}

	@ParameterizedTest
	@ValueSource(strings = {"system:package:list", "system:tenant:list", "system:package:update"})
	void subscribersRequireBothPermissions(String permission) throws Exception {
		grant(permission);
		this.mvc.perform(get("/system/package/44").param("view", "tenants")).andExpect(status().isForbidden());
		verifyNoInteractions(this.queries, this.commands);
	}

	@Test
	void subscriberSearchRestoresOneLayerOfEscapingAndScopesByPath() throws Exception {
		grant("system:package:list", "system:tenant:list");
		PackageSubscriberVO enterprise = new PackageSubscriberVO(14L, "foo", "A&B", "ACTIVE");
		when(this.queries.subscribers(eq(44L), any())).thenReturn(PageResult.of(List.of(enterprise), 1L, 1, 10));
		this.mvc.perform(get("/system/package/44").param("view", "tenants").param("keyword", "A&B"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.data.records[0].tenantCode").value("foo"))
			.andExpect(jsonPath("$.data.records[0].contactPhone").doesNotExist());
		verify(this.queries).subscribers(eq(44L), argThat(query -> "A&B".equals(query.getKeyword())));
	}

	@Test
	void pageAcceptsLiteralAmpersandsAndRejectsUnrecognizedBindingFilters() throws Exception {
		grant("system:package:list");
		this.mvc.perform(get("/system/package/page").param("binding", "unknown")).andExpect(status().isBadRequest());
		verifyNoInteractions(this.queries);
		this.mvc.perform(get("/system/package/page").param("keyword", "A&amp;B").param("binding", "BOUND"))
			.andExpect(status().isOk());
		verify(this.queries).page(argThat(query -> "A&amp;B".equals(query.getKeyword())
				&& "BOUND".equals(query.getBinding())));
	}

	@Test
	void deleteForwardsConfirmedRevision() throws Exception {
		grant("system:package:delete");
		this.mvc.perform(delete("/system/package/44").param("expectedRevision", "r1"))
			.andExpect(status().isOk());
		verify(this.commands).delete(44L, "r1");
	}

	@ParameterizedTest
	@ValueSource(strings = {"[null]", "[0]", "[-1]", "[]"})
	void badResourceIdsAreRejectedBeforeCommandDispatch(String ids) throws Exception {
		grant("system:package:create", "system:package:update");
		this.mvc.perform(post("/system/package").contentType(MediaType.APPLICATION_JSON)
			.content("{\"packageCode\":\"plan\",\"packageName\":\"企业版\",\"resourceIds\":" + ids + "}"))
			.andExpect(status().isBadRequest());
		this.mvc.perform(post("/system/package/impact-preview").contentType(MediaType.APPLICATION_JSON)
			.content("{\"packageId\":44,\"resourceIds\":" + ids + "}")).andExpect(status().isBadRequest());
		this.mvc.perform(put("/system/package").contentType(MediaType.APPLICATION_JSON)
			.content("{\"id\":44,\"packageName\":\"企业版\",\"resourceIds\":" + ids + "}"))
			.andExpect(status().isBadRequest());
		verifyNoInteractions(this.commands, this.queries);
	}
}
