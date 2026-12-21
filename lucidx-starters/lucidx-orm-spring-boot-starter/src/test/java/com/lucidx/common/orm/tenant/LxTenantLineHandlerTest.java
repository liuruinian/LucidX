package com.lucidx.common.orm.tenant;

import java.util.ArrayList;
import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.orm.property.LxTenantProperties;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.schema.Column;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("租户行级拦截器")
class LxTenantLineHandlerTest {

	private static final LxTenant TENANT_A = LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L);

	@AfterEach
	void tearDown() {
		TenantContextHolder.clear();
		TenantIgnoreStatements.reset();
	}

	@Test
	@DisplayName("有上下文时返回当前租户 ID，普通表不忽略")
	void shouldAttachTenantConditionForNormalTable() {
		TenantContextHolder.set(TENANT_A);
		LxTenantLineHandler handler = handler("lx_sys_user");

		assertThat(handler.ignoreTable("t_demo_order")).isFalse();
		assertThat(((LongValue) handler.getTenantId()).getValue()).isEqualTo(1L);
	}

	@Test
	@DisplayName("没有租户上下文时抛 TENANT_REQUIRED，而不是放行全表")
	void shouldFailWhenNoTenantContext() {
		LxTenantLineHandler handler = handler();

		assertThat(handler.ignoreTable("t_demo_order")).isFalse();
		assertThatThrownBy(handler::getTenantId)
			.isInstanceOf(ServiceException.class)
			.extracting(failure -> ((ServiceException) failure).getCode())
			.isEqualTo(ErrorCode.TENANT_REQUIRED.getCode());
	}

	@Test
	@DisplayName("平台全租户视图只忽略 SELECT 的租户条件")
	void platformWideShouldIgnoreOnlySelect() {
		TenantContextHolder.set(LxTenant.platformWide(9L, "platform", 0L));
		LxTenantLineHandler handler = handler();
		MappedStatement select = org.mockito.Mockito.mock(MappedStatement.class);
		org.mockito.Mockito.when(select.getSqlCommandType()).thenReturn(SqlCommandType.SELECT);
		TenantIgnoreStatements.bind(select);

		assertThat(handler.ignoreTable("t_demo_order")).isTrue();

		MappedStatement insert = org.mockito.Mockito.mock(MappedStatement.class);
		org.mockito.Mockito.when(insert.getSqlCommandType()).thenReturn(SqlCommandType.INSERT);
		TenantIgnoreStatements.bind(insert);
		assertThat(handler.ignoreTable("t_demo_order")).isFalse();
		assertThat(((LongValue) handler.getTenantId()).getValue()).isEqualTo(9L);
	}

	@Test
	@DisplayName("白名单忽略大小写、库名前缀与引号")
	void ignoreTablesShouldBeNormalized() {
		TenantContextHolder.set(TENANT_A);
		LxTenantLineHandler handler = handler("LX_SYS_USER", "public.lx_sys_resource");

		assertThat(handler.ignoreTable("lx_sys_user")).isTrue();
		assertThat(handler.ignoreTable("\"public\".\"LX_SYS_RESOURCE\"")).isTrue();
		assertThat(handler.ignoreTable("lx_sys_role")).isFalse();
	}

	@Test
	@DisplayName("SQL 已显式写 tenant_id 时不重复补列")
	void shouldSkipInsertWhenTenantColumnProvided() {
		TenantContextHolder.set(TENANT_A);
		LxTenantLineHandler handler = handler();

		assertThat(handler.ignoreInsert(List.of(new Column("tenant_id")), "tenant_id")).isTrue();
		assertThat(handler.ignoreInsert(List.of(new Column("name")), "tenant_id")).isFalse();
	}

	private LxTenantLineHandler handler(String... ignoreTables) {
		LxTenantProperties properties = new LxTenantProperties();
		properties.setIgnoreTables(List.of(ignoreTables));
		return new LxTenantLineHandler(properties);
	}

	@Test
	void setIgnoreTablesProtectsTheIsolationRulesFromLaterChanges() {
		LxTenantProperties settings = new LxTenantProperties();
		List<String> tables = new ArrayList<>(List.of("lx_sys_resource"));
		settings.setIgnoreTables(tables);
		tables.add("lx_sys_user");
		assertThat(settings.getIgnoreTables()).containsExactly("lx_sys_resource");
		assertThatThrownBy(settings.getIgnoreTables()::clear).isInstanceOf(UnsupportedOperationException.class);
	}
}
