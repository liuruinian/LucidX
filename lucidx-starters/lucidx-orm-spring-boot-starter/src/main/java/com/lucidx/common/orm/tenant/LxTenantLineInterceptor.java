package com.lucidx.common.orm.tenant;

import java.time.Duration;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.lucidx.common.tenant.TenantContextHolder;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.insert.Insert;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import org.jspecify.annotations.Nullable;

import org.springframework.util.ConcurrentLruCache;

/**
 * 复用单表查询的不可变语法结构。只在内置 ROW 处理器下使用，写入和复杂查询走原拦截器。
 * 不能缓存已经带入租户或豁免决定的 SQL，也不能在线程间共享可变的解析树。
 */
public final class LxTenantLineInterceptor extends TenantLineInnerInterceptor {
	private static final int MAX_LENGTH = 4096;
	private static final long TTL_NANOS = Duration.ofMinutes(15).toNanos();
	private static final String SLOT = "__lx_tenant_condition__";
	private static final Pattern SPACE = Pattern.compile("[ \\t\\r\\n]+");
	private static final Pattern EDGES = Pattern.compile("^ | $");
	private static final Pattern SIMPLE = Pattern.compile("(?i)select [a-z_.,()?!*<>= ]+");
	private static final Pattern EXCLUDED = Pattern.compile(
		"(?i)__lx_|\\b(?:select|join|with|union|intersect|except|into|true|false)\\b");

	private final LongSupplier ticker;
	private final ConcurrentLruCache<String, Plan> plans;

	public LxTenantLineInterceptor(LxTenantLineHandler handler) {
		this(handler, 256, System::nanoTime);
	}

	LxTenantLineInterceptor(LxTenantLineHandler handler, int capacity, LongSupplier ticker) {
		super(handler);
		this.ticker = ticker;
		this.plans = new ConcurrentLruCache<>(capacity, sql -> new Compiler().compile(sql, ticker.getAsLong()));
	}

	@Override
	public String parserSingle(String sql, @Nullable Object context) {
		if (context != null || !TenantIgnoreStatements.isSelect() || sql.length() > MAX_LENGTH
				|| getTenantLineHandler().getClass() != LxTenantLineHandler.class) {
			return super.parserSingle(sql, context);
		}
		String normalized = EDGES.matcher(SPACE.matcher(sql).replaceAll(" ")).replaceAll("");
		if (!SIMPLE.matcher(normalized).matches()
				|| EXCLUDED.matcher(normalized).region(6, normalized.length()).find()) {
			return super.parserSingle(sql, context);
		}
		Plan plan = this.plans.get(normalized);
		if (this.ticker.getAsLong() - plan.created() >= TTL_NANOS) {
			this.plans.remove(normalized);
			plan = this.plans.get(normalized);
		}
		if (plan.table() == null) {
			return super.parserSingle(sql, context);
		}

		// 每次交给 MP 判断当前语句、租户及平台视图，并从可信上下文生成完整的条件表达式。
		Expression tenant = super.buildTableExpression(new Table(plan.table()), null, null);
		return tenant == null ? plan.original() : plan.scoped().replace(SLOT, tenant.toString());
	}

	@Override
	protected void processInsert(Insert insert, int index, String sql, @Nullable Object context) {
		if (!getTenantLineHandler().ignoreTable(insert.getTable().getName())) {
			TenantInsertGuard.validate(insert, TenantContextHolder.require().tenantId());
		}
		super.processInsert(insert, index, sql, context);
	}

	private record Plan(@Nullable String table, String original, String scoped, long created) {
	}

	/** 仅在缓存未命中时创建。让 MP 决定括号、WHERE 与 ORDER BY 的位置。 */
	private static final class Compiler extends TenantLineInnerInterceptor {
		private @Nullable String table;
		private String original = "";
		private int slots;

		Plan compile(String sql, long created) {
			String scoped = super.parserSingle(sql, null);
			int first = scoped.indexOf(SLOT);
			if (this.slots != 1 || first < 0 || first != scoped.lastIndexOf(SLOT)) {
				return new Plan(null, "", "", created);
			}
			return new Plan(this.table, this.original, scoped, created);
		}

		@Override
		protected void processSelect(Select select, int index, String sql, @Nullable Object context) {
			if (select instanceof PlainSelect plain && plain.getFromItem() instanceof Table source
					&& source.getAlias() == null && plain.getJoins() == null && plain.getWithItemsList() == null) {
				this.table = source.getName();
				this.original = plain.toString();
				super.processSelect(select, index, sql, context);
			}
		}

		@Override
		public Expression buildTableExpression(Table source, @Nullable Expression where, @Nullable String segment) {
			this.slots++;
			return new Column(SLOT);
		}
	}
}
