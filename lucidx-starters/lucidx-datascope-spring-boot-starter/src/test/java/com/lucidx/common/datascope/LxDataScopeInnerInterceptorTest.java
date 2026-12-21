package com.lucidx.common.datascope;

import java.util.List;
import java.util.Set;

import com.lucidx.common.permission.DataScope;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopePolicyProvider;
import com.lucidx.common.permission.DataScopeTable;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import org.apache.ibatis.builder.StaticSqlSource;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.RowBounds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LxDataScopeInnerInterceptorTest {
	private final DataScopePolicy policy = new DataScopePolicy(1L, 2L, 3L, "order:read", false,
			true, Set.of(), Set.of(), null, null);

	@AfterEach
	void clear() {
		TenantContextHolder.clear();
	}

	@Test
	void publicTablesHaveExplicitlyNoBusinessOwnershipMapping() {
		BoundSql bound = statement("read", "select * from global_dictionary").getBoundSql(null);
		interceptor(permission -> null).beforeQuery(null, statement("read", "select * from global_dictionary"),
				null, RowBounds.DEFAULT, null, bound);
		assertThat(bound.getSql()).isEqualTo("select * from global_dictionary");
	}

	@Test
	void mapperOperationAndIdentityAreAppliedOnce() {
		TenantContextHolder.set(LxTenant.of(1L, "test", IsolationMode.ROW, 3L));
		MappedStatement ms = statement("read", "select * from orders");
		BoundSql bound = ms.getBoundSql(null);
		LxDataScopeInnerInterceptor interceptor = interceptor(permission -> this.policy);
		interceptor.beforeQuery(null, ms, null, RowBounds.DEFAULT, null, bound);
		String sql = bound.getSql();
		interceptor.beforeQuery(null, ms, null, RowBounds.DEFAULT, null, bound);
		assertThat(bound.getSql()).isEqualTo(sql).contains("tenant_id = 1", "owner_user_id = 2");
	}

	@Test
	void missingContextAndPlatformWideAreRejected() {
		assertThatThrownBy(() -> query(interceptor(permissionName -> this.policy), "read", "select * from orders"))
				.hasMessageContaining("租户");
		TenantContextHolder.set(LxTenant.platformWide(1L, "platform", 3));
		assertThatThrownBy(() -> query(interceptor(permissionName -> this.policy), "read", "select * from orders"))
				.hasMessageContaining("平台全租户");
	}

	@Test
	void missingAndMismatchedPoliciesFailClosed() {
		TenantContextHolder.set(LxTenant.of(1L, "test", IsolationMode.ROW, 3));
		assertThatThrownBy(() -> query(interceptor(permissionName -> null), "read", "select * from orders"))
				.hasMessageContaining("策略缺失");
		for (DataScopePolicy wrong : List.of(DataScopePolicy.deny(2L, 2L, 3L, "order:read"),
				DataScopePolicy.deny(1L, 2L, 4L, "order:read"), DataScopePolicy.deny(1L, 2L, 3L, "order:write"))) {
			assertThatThrownBy(() -> query(interceptor(permissionName -> wrong), "read", "select * from orders"))
					.hasMessageContaining("不匹配");
		}
	}

	@Test
	void annotationMissingAmbiguousAndMalformedSqlAreRejected() {
		TenantContextHolder.set(LxTenant.of(1L, "test", IsolationMode.ROW, 3));
		assertThatThrownBy(() -> query(interceptor(permissionName -> this.policy), "undeclared",
				"select * from orders"))
				.hasMessageContaining("操作声明");
		assertThatThrownBy(() -> query(interceptor(permissionName -> this.policy), "overloaded",
				"select * from orders"))
				.hasMessageContaining("重载");
		assertThatThrownBy(() -> query(interceptor(permissionName -> this.policy), "invalid", "select * from orders"))
				.hasMessageContaining("操作声明");
		assertThatThrownBy(() -> query(interceptor(permissionName -> this.policy), "read",
				"select * from orders where )"))
				.hasMessageContaining("解析");
		LxDataScopeInnerInterceptor multi = new LxDataScopeInnerInterceptor(permissionName -> this.policy,
				List.of(DataScopeTable.standard("orders"), DataScopeTable.standard("products")));
		assertThatThrownBy(() -> query(multi, "read", "select * from orders join products on orders.id=products.id"))
				.hasMessageContaining("一个业务表");
	}

	private LxDataScopeInnerInterceptor interceptor(DataScopePolicyProvider provider) {
		return new LxDataScopeInnerInterceptor(provider, List.of(DataScopeTable.standard("orders")));
	}

	private void query(LxDataScopeInnerInterceptor interceptor, String method, String sql) {
		MappedStatement ms = statement(method, sql);
		interceptor.beforeQuery(null, ms, null, RowBounds.DEFAULT, null, ms.getBoundSql(null));
	}

	private MappedStatement statement(String method, String sql) {
		Configuration config = new Configuration();
		return new MappedStatement.Builder(config, Mapper.class.getName() + "." + method,
				new StaticSqlSource(config, sql), SqlCommandType.SELECT).build();
	}

	public interface Mapper {
		@DataScope("order:read")
		List<Long> read();

		List<Long> undeclared();

		@DataScope("order:read")
		List<Long> overloaded();

		@DataScope("order:read")
		List<Long> overloaded(long id);

		@DataScope("x OR 1=1")
		List<Long> invalid();
	}
}
