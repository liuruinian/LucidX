package com.lucidx.common.datascope;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopeTable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataScopeQueryPlansTest {
	private static final DataScopeTable ORDERS = DataScopeTable.standard("orders");

	private static final DataScopePolicy SELF = policy(1023);

	private final DataScopeQueryPlans plans = new DataScopeQueryPlans(2);

	@Test
	void onlyStructureIsReusedAcrossTenantsAndPermissionChanges() {
		String template =
			"select id from orders o where (title = ? or code = ?) and o.tenant_id = %d order by id limit ?";
		String first = this.plans.rewrite(template.formatted(1023), ORDERS, SELF);
		DataScopePolicy denied = DataScopePolicy.deny(2056L, 3124L, 2L, "order:read");
		String second = this.plans.rewrite(template.replace(" from", "\n   from").formatted(2056), ORDERS, denied);

		assertThat(first).contains("o.tenant_id = 1023", "o.owner_user_id = 11023");
		assertThat(second)
			.contains("o.tenant_id = 2056", "1 = 0", "title = ? OR code = ?", "ORDER BY id LIMIT ?")
			.doesNotContain("1023", "owner_user_id", "__lx_");
		assertThat(this.plans.structures().size()).isOne();
		assertThat(this.plans.structures().toString())
			.doesNotContain("1023", "2056", "11023", "3124", "tenant_id =", "owner_user_id =", "1 = 0");
	}

	@Test
	void parameterOrderAndOriginalTenantPredicateSurviveWhenTheFilterConflicts() {
		String original = "select id from orders where id = ? and tenant_id = 1023";
		this.plans.rewrite(original, ORDERS, SELF);

		String result = this.plans.rewrite(original.replace("1023", "9021"), ORDERS, SELF);

		assertThat(result).contains(
			"(id = ? AND tenant_id = 9021) AND (orders.tenant_id = 1023 AND (orders.owner_user_id = 11023))");
		assertThat(this.plans.structures().size()).isOne();
	}

	@Test
	void skipsLiteralsCommentsNonTrivialTenantFiltersAndWrites() {
		for (String sql : List.of(
			"select * from orders where code = 'SECRET'",
			"select * from orders where id = 12345",
			"select * from orders where tenant_id = ?",
			"select * from orders where tenant_id = 1023 OR tenant_id = 2056",
			"select /* custom */ id from orders",
			"select * from orders where id = ? and __lx_current_tenant__ = ?",
			"select * from orders where " + " ".repeat(4096) + "id = ?",
			"update orders set title = ? where id = ?",
			"delete from orders where id = ?"
		)) {
			assertThat(this.plans.rewrite(sql, ORDERS, SELF)).contains("orders.owner_user_id = 11023");
		}
		assertThat(this.plans.rewrite("insert into orders(id) values (?)", ORDERS, SELF)).contains("11023");
		assertThat(this.plans.structures().size()).isZero();
	}

	@Test
	void equalityOutsideWhereClauseCanNeverBecomeACachedTenantSlot() {
		String sql = "select id from orders where active = ? order by active and tenant_id = 1023";

		String rewritten = this.plans.rewrite(sql, ORDERS, SELF);

		assertThat(rewritten)
			.contains("tenant_id = 1023", "orders.owner_user_id = 11023")
			.doesNotContain("__lx_");
		assertThat(this.plans.structures()).isEmpty();
	}

	@Test
	void invalidControlCharacterCannotBeTrimmedIntoAnAcceptedCachedQuery() {
		String invalid = Character.toString(0) + "select id from orders";

		assertThatThrownBy(() -> this.plans.rewrite(invalid, ORDERS, SELF))
			.isInstanceOf(com.lucidx.common.core.ServiceException.class);
		assertThat(this.plans.structures()).isEmpty();
	}

	@Test
	void coldAndWarmPathsBothRejectUnsupportedStatements() {
		this.plans.rewrite("select * from orders", ORDERS, SELF);
		for (String sql : List.of(
			"select * from orders join other on orders.id = other.id",
			"select * from orders where id in (select id from orders)",
			"select * into stolen from orders",
			"select * from other",
			"select * from orders where )"
		)) {
			assertThatThrownBy(() -> this.plans.rewrite(sql, ORDERS, SELF))
				.isInstanceOf(com.lucidx.common.core.ServiceException.class);
		}
		assertThat(this.plans.structures().size()).isOne();
	}

	@Test
	void evictsLeastRecentlyUsedPlanAndKeepsAliasesAndMappingsSeparate() {
		String first = "select * from orders";
		String second = "select id from orders";
		DataScopeTable different = new DataScopeTable("orders", "tenant_id", "creator", "department", "organization");
		this.plans.rewrite(first, ORDERS, SELF);
		this.plans.rewrite(second, ORDERS, SELF);
		this.plans.rewrite(first, ORDERS, SELF);
		String result = this.plans.rewrite(first, different, SELF);

		assertThat(result).contains("orders.creator = 11023").doesNotContain("owner_user_id");
		assertThat(this.plans.structures().size()).isEqualTo(2);
		assertThat(this.plans.structures().toString()).doesNotContain(second);
		assertThatThrownBy(() -> new DataScopeQueryPlans(0)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void concurrentRendersNeverSharePredicates() throws Exception {
		try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
			List<? extends Future<?>> calls = IntStream.range(2000, 2100)
				.mapToObj(id -> executor.submit(() -> {
					String sql = "select id from orders where tenant_id = " + id;
					String rewritten = this.plans.rewrite(sql, ORDERS, policy(id));
					assertThat(rewritten)
						.contains("WHERE (tenant_id = " + id + ") AND (orders.tenant_id = " + id)
						.contains("orders.owner_user_id = " + (10000 + id));
				}))
				.toList();
			for (Future<?> call : calls) {
				call.get();
			}
		}
		assertThat(this.plans.structures().size()).isOne();
	}

	private static DataScopePolicy policy(long id) {
		return new DataScopePolicy(id, id + 10000, 1L, "order:read", false, true, Set.of(), Set.of(), null, null);
	}
}
