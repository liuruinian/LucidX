package com.lucidx.system.adapter.web;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.io.RowError;
import com.lucidx.common.io.SheetFormat;
import com.lucidx.system.app.service.AssetExchangeService;
import com.lucidx.system.app.service.AssetImportRejected;
import com.lucidx.system.app.vo.AssetImportReport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(AssetExchangeWebTest.Config.class)
class AssetExchangeWebTest {
	private final AssetExchangeController controller;

	private final AssetExchangeService exchange;

	@Autowired
	AssetExchangeWebTest(AssetExchangeController controller, AssetExchangeService exchange) {
		this.controller = controller;
		this.exchange = exchange;
	}

	@AfterEach
	void clear() {
		reset(this.exchange);
		SecurityContextHolder.clearContext();
	}

	@Test
	void requiresTheOrdinaryOperationAndTheBulkOperation() {
		MockMultipartFile file = new MockMultipartFile("file", new byte[1]);
		MockHttpServletResponse response = new MockHttpServletResponse();

		for (String operation : List.of("import", "create", "export", "list")) {
			as(operation);
			assertThatThrownBy(() -> this.controller.importSheet(SheetFormat.CSV, file))
					.isInstanceOf(AccessDeniedException.class);
			assertThatThrownBy(() -> this.controller.exportSheet(SheetFormat.CSV, response))
					.isInstanceOf(AccessDeniedException.class);
		}
		verifyNoInteractions(this.exchange);
	}

	@Test
	void reportsZeroInsertedWhenValidationRejectedTheBatch() throws IOException {
		as("import", "create");
		AssetImportRejected rejected = mock(AssetImportRejected.class);
		when(rejected.errors()).thenReturn(List.of(new RowError(2, "格式错误")));
		when(this.exchange.importSheet(eq(SheetFormat.CSV), any())).thenThrow(rejected).thenReturn(1);
		MockMultipartFile file = new MockMultipartFile("file", new byte[1]);

		AssetImportReport first = this.controller.importSheet(SheetFormat.CSV, file).data();
		AssetImportReport second = this.controller.importSheet(SheetFormat.CSV, file).data();

		assertThat(first.inserted()).isZero();
		assertThat(first.errors()).containsExactly(new RowError(2, "格式错误"));
		assertThat(second.inserted()).isOne();
		assertThat(second.errors()).isEmpty();
	}

	@Test
	void publishesOnlyAfterTheEntireExportAndItsAuditHaveSucceeded() throws IOException {
		as("export", "list");
		MockHttpServletResponse first = new MockHttpServletResponse();
		MockHttpServletResponse second = new MockHttpServletResponse();
		when(this.exchange.exportSheet(any(), any())).thenAnswer(call -> {
			call.getArgument(1, OutputStream.class).write(42);
			if (call.getArgument(0) == SheetFormat.XLSX) {
				throw new ServiceException(ErrorCode.SYSTEM_ERROR);
			}
			return 1;
		});

		assertThatThrownBy(() -> this.controller.exportSheet(SheetFormat.XLSX, first))
				.isInstanceOf(ServiceException.class);
		this.controller.exportSheet(SheetFormat.CSV, second);

		assertThat(first.getContentAsByteArray()).isEmpty();
		assertThat(first.isCommitted()).isFalse();
		assertThat(second.getContentAsByteArray()).containsExactly(42);
		assertThat(second.getHeader(HttpHeaders.CONTENT_DISPOSITION)).contains("attachment", "assets.csv");
		assertThat(second.getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
		assertThat(second.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
	}

	private void as(String... operations) {
		List<SimpleGrantedAuthority> grants = Arrays.stream(operations)
			.map(operation -> new SimpleGrantedAuthority("system:asset:" + operation))
			.toList();
		UsernamePasswordAuthenticationToken actor = UsernamePasswordAuthenticationToken.authenticated("tester",
				null, grants);
		SecurityContextHolder.getContext().setAuthentication(actor);
	}

	@Configuration(proxyBeanMethods = false)
	@EnableMethodSecurity
	static class Config {
		@Bean
		AssetExchangeService exchange() {
			return mock(AssetExchangeService.class);
		}

		@Bean
		AssetExchangeController controller(AssetExchangeService exchange) {
			return new AssetExchangeController(exchange);
		}
	}
}
