package com.lucidx.common.orm.tenant;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.insert.Insert;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantInsertGuardTest {

	private static final LxTenant TENANT = LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L);

	@AfterEach
	void clearContext() {
		TenantContextHolder.clear();
		TenantIgnoreStatements.reset();
	}

	@Test
	void acceptsTheCurrentTenantLiteral() {
		TenantContextHolder.set(TENANT);
		assertThatCode(() -> validate("insert into orders (id, tenant_id) values (10, 1)"))
				.doesNotThrowAnyException();
	}

	@Test
	void rejectsAForeignTenantLiteral() {
		TenantContextHolder.set(TENANT);
		assertThatThrownBy(() -> validate("insert into orders (id, tenant_id) values (10, 2)"))
				.isInstanceOf(ServiceException.class)
				.extracting(failure -> ((ServiceException) failure).getCode())
				.isEqualTo(ErrorCode.CROSS_TENANT_DENIED.getCode());
	}

	@Test
	void rejectsParameterizedTenantValuesFailClosed() {
		TenantContextHolder.set(TENANT);
		assertThatThrownBy(() -> validate("insert into orders (id, tenant_id) values (?, ?)"))
				.isInstanceOf(ServiceException.class)
				.extracting(failure -> ((ServiceException) failure).getCode())
				.isEqualTo(ErrorCode.CROSS_TENANT_DENIED.getCode());
	}

	@Test
	void leavesInsertsWithoutTenantColumnToTheInterceptor() {
		TenantContextHolder.set(TENANT);
		assertThatCode(() -> validate("insert into orders (id) values (10)"))
				.doesNotThrowAnyException();
	}

	private void validate(String sql) {
		try {
			Statement statement = CCJSqlParserUtil.parse(sql);
			TenantInsertGuard.validate((Insert) statement, TENANT.tenantId());
		}
		catch (Exception failure) {
			if (failure instanceof ServiceException serviceException) {
				throw serviceException;
			}
			throw new IllegalStateException(failure);
		}
	}
}
