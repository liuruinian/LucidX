package com.lucidx.common.datascope;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.SequencedMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopeTable;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import org.jspecify.annotations.Nullable;

/** 只复用简单 SELECT 的不可变结构。租户插件已写入的等值条件只存在于本次调用中。 */
final class DataScopeQueryPlans {
	private static final int MAX_LENGTH = 4096;

	private static final String TENANT_SLOT = "__lx_current_tenant__";

	private static final Pattern SIMPLE = Pattern.compile("(?i)select [a-z0-9_.,()?!*<>= ]+");

	private static final Pattern SPACES = Pattern.compile("[ \\t\\r\\n]+");

	private static final Pattern LITERAL = Pattern.compile("\\b[0-9]");

	private static final Pattern AFTER_WHERE = Pattern.compile(
		"(?i)\\b(?:order by|group by|having|limit|offset|fetch|for|window|qualify)\\b"
	);

	private static final Pattern LAST_EQUALITY = Pattern.compile(
		"(?i)\\b(?:where|and) ((?:[a-z_][a-z0-9_]*\\.)?([a-z_][a-z0-9_]*) *= *[0-9]{1,19})"
			+ "(?=$| (?:order by|group by|limit|offset|for update)\\b)"
	);

	private final DataScopeSqlRewriter rewriter = new DataScopeSqlRewriter();

	private final SequencedMap<Structure, DataScopeSqlRewriter.SelectTemplate> plans =
		new LinkedHashMap<>(16, 0.75f, true);

	private final int capacity;

	DataScopeQueryPlans(int capacity) {
		if (capacity < 1) {
			throw new IllegalArgumentException("SQL 结构缓存容量必须为正数");
		}
		this.capacity = capacity;
	}

	String rewrite(String sql, DataScopeTable mapping, DataScopePolicy policy) {
		if (sql.indexOf('\0') >= 0) {
			throw DataScopeSqlRewriter.denied("受控 SQL 包含非法空字符");
		}
		Query query = normalize(sql, mapping);
		if (query == null) {
			return this.rewriter.rewrite(parse(sql), mapping, policy);
		}

		DataScopeSqlRewriter.SelectTemplate template = plan(query.structure());
		String prefix = template.beforeScope().replace(TENANT_SLOT, query.tenantPredicate());
		return prefix + this.rewriter.conditionSql(template.alias(), mapping, policy) + template.afterScope();
	}

	private @Nullable Query normalize(String sql, DataScopeTable mapping) {
		if (sql.length() > MAX_LENGTH) {
			return null;
		}

		String normalized = SPACES.matcher(sql).replaceAll(" ");
		if (normalized.startsWith(" ")) {
			normalized = normalized.substring(1);
		}
		if (normalized.endsWith(" ")) {
			normalized = normalized.substring(0, normalized.length() - 1);
		}
		if (!SIMPLE.matcher(normalized).matches() || normalized.toLowerCase(Locale.ROOT).contains("__lx_")) {
			return null;
		}

		String tenantPredicate = "";
		Matcher equality = LAST_EQUALITY.matcher(normalized);
		if (equality.find() && mapping.tenantColumn().equalsIgnoreCase(equality.group(2))) {
			// ORDER BY、HAVING 等也能包含 AND。只有 WHERE 内的槽会被安全地放回过滤前缀。
			String prefix = normalized.substring(0, equality.start(1));
			if (!prefix.toLowerCase(Locale.ROOT).contains(" where ") || AFTER_WHERE.matcher(prefix).find()) {
				return null;
			}
			tenantPredicate = equality.group(1);
			normalized = normalized.substring(0, equality.start(1))
				+ TENANT_SLOT + normalized.substring(equality.end(1));
		}
		String tenantColumn = mapping.tenantColumn().toLowerCase(Locale.ROOT);
		if (normalized.toLowerCase(Locale.ROOT).contains(tenantColumn) || LITERAL.matcher(normalized).find()) {
			return null;
		}
		return new Query(new Structure(normalized, mapping), tenantPredicate);
	}

	private DataScopeSqlRewriter.SelectTemplate plan(Structure key) {
		synchronized (this.plans) {
			DataScopeSqlRewriter.SelectTemplate cached = this.plans.get(key);
			if (cached != null) {
				return cached;
			}
		}

		// 并发冷启动可以重复解析，避免慢查询阻塞其他键。永远不共享可变 AST。
		DataScopeSqlRewriter.SelectTemplate compiled = this.rewriter.compile(parse(key.sql()), key.table());
		synchronized (this.plans) {
			this.plans.put(key, compiled);
			if (this.plans.size() > this.capacity) {
				this.plans.pollFirstEntry();
			}
		}
		return compiled;
	}

	Map<Structure, DataScopeSqlRewriter.SelectTemplate> structures() {
		synchronized (this.plans) {
			return Map.copyOf(this.plans);
		}
	}

	private Statement parse(String sql) {
		try {
			return CCJSqlParserUtil.parse(sql);
		}
		catch (JSQLParserException failure) {
			throw DataScopeSqlRewriter.denied("无法安全解析受控 SQL");
		}
	}

	record Structure(String sql, DataScopeTable table) {
	}

	private record Query(Structure structure, String tenantPredicate) {
	}
}
