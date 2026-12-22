package com.lucidx.common.orm.tenant;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import javax.sql.DataSource;

import com.baomidou.mybatisplus.extension.parser.JsqlParserGlobal;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.orm.autoconfigure.LxOrmAutoConfiguration;
import com.lucidx.common.orm.it.DemoOrderMapper;
import com.lucidx.common.orm.property.LxTenantProperties;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

class TenantSelectPlanTest {
	private static final String SQL = "select id, count(*) over () as total from t_demo_order "
		+ "where name = ? or id = ? order by id";

	private static final LxTenant FIRST = LxTenant.of(71L, "first", IsolationMode.ROW, 0L);
	private static final LxTenant SECOND = LxTenant.of(82L, "second", IsolationMode.ROW, 0L);

	@AfterEach
	void cleanup() {
		TenantContextHolder.clear();
		TenantIgnoreStatements.reset();
	}

	@Test
	void sameShapeParsesOnceButReappliesCurrentTenantAndExemptions() {
		new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(LxOrmAutoConfiguration.class))
			.withBean(DataSource.class, () -> mock(DataSource.class))
			.run(context -> {
				TenantLineInnerInterceptor interceptor = (TenantLineInnerInterceptor)
					context.getBean(MybatisPlusInterceptor.class).getInterceptors().get(1);
				bind("selectTenantIdById");
				try (MockedStatic<JsqlParserGlobal> parser = mockStatic(JsqlParserGlobal.class, CALLS_REAL_METHODS)) {
					TenantContextHolder.set(LxTenant.platformWide(9L, "platform", 0L));
					assertThat(interceptor.parserSingle(SQL, null)).doesNotContain("tenant_id");
					TenantContextHolder.set(FIRST);
					assertThat(interceptor.parserSingle(SQL, null)).contains("(name = ? OR id = ?) AND tenant_id = 71");
					bind("countAllCrossTenant");
					assertThat(interceptor.parserSingle(SQL, null)).doesNotContain("tenant_id");
					bind("selectTenantIdById");
					TenantContextHolder.set(SECOND);
					assertThat(interceptor.parserSingle(SQL, null)).contains("tenant_id = 82").doesNotContain("71");
					TenantContextHolder.clear();
					assertThatThrownBy(() -> interceptor.parserSingle(SQL, null)).isInstanceOf(ServiceException.class);
					parser.verify(() -> JsqlParserGlobal.parse(SQL));
				}
			});
	}

	@Test
	void optimizedOutputMatchesStockForWindowQueriesAndComplexFallbacks() {
		LxTenantProperties properties = new LxTenantProperties();
		properties.setIgnoreTables(List.of("lx_sys_tenant"));
		TenantLineInnerInterceptor reference = new TenantLineInnerInterceptor(new LxTenantLineHandler(properties));
		new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(LxOrmAutoConfiguration.class))
			.withPropertyValues("lucidx.tenant.ignore-tables[0]=lx_sys_tenant")
			.withBean(DataSource.class, () -> mock(DataSource.class))
			.run(context -> {
				TenantLineInnerInterceptor interceptor = (TenantLineInnerInterceptor)
					context.getBean(MybatisPlusInterceptor.class).getInterceptors().get(1);
				bind("selectTenantIdById");
				for (LxTenant tenant : List.of(FIRST, SECOND, LxTenant.platformWide(9L, "platform", 0L))) {
					TenantContextHolder.set(tenant);
					for (String sql : List.of(SQL, "select id from lx_sys_tenant where id = ?",
						"SELECT id FROM t_demo_order", "select id from t_demo_order where id = 41",
						"select * from t_demo_order where id in (select id from t_demo_user)",
						"select a.id from t_demo_order a join t_demo_user b on a.id = b.id",
						"select id from t_demo_order where name = 'two  spaces'",
						"select id from t_demo_order where name = ? /* comment */",
						"select id from t_demo_order where id = ? union select id from t_demo_user")) {
						assertThat(interceptor.parserSingle(sql, null))
							.isEqualTo(reference.parserSingle(sql, null));
					}
				}
			});
	}

	@Test
	void boundedCacheEvictsAndExpiresWithoutRetainingRequestLiterals() {
		AtomicLong nanos = new AtomicLong();
		LxTenantLineInterceptor interceptor = new LxTenantLineInterceptor(
			new LxTenantLineHandler(new LxTenantProperties()), 1, nanos::get);
		TenantContextHolder.set(FIRST);
		bind("selectTenantIdById");
		String literal = "select id from t_demo_order where id = 141";
		try (MockedStatic<JsqlParserGlobal> parser = mockStatic(JsqlParserGlobal.class, CALLS_REAL_METHODS)) {
			interceptor.parserSingle(SQL, null);
			interceptor.parserSingle(SQL.replace(" from ", "\n\tfrom "), null);
			interceptor.parserSingle(literal, null);
			interceptor.parserSingle(literal, null);
			interceptor.parserSingle(SQL, null);
			parser.verify(() -> JsqlParserGlobal.parse(literal), times(2));
			parser.verify(() -> JsqlParserGlobal.parse(SQL));
			nanos.addAndGet(Duration.ofMinutes(15).toNanos());
			interceptor.parserSingle(SQL, null);
			parser.verify(() -> JsqlParserGlobal.parse(SQL), times(2));
			interceptor.parserSingle("select name from t_demo_order", null);
			interceptor.parserSingle(SQL, null);
			parser.verify(() -> JsqlParserGlobal.parse(SQL), times(3));
		}
	}

	private static void bind(String method) {
		MappedStatement statement = mock(MappedStatement.class);
		when(statement.getId()).thenReturn(DemoOrderMapper.class.getName() + "." + method);
		when(statement.getSqlCommandType()).thenReturn(SqlCommandType.SELECT);
		TenantIgnoreStatements.bind(statement);
	}
}
