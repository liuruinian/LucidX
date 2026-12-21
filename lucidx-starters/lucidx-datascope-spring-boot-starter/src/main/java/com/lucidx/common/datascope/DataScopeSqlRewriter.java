package com.lucidx.common.datascope;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopeTable;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.NullValue;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.delete.Delete;
import net.sf.jsqlparser.statement.insert.Insert;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.update.Update;

/**
 * 首版支持单表读、统计、导出、更新、删除及 VALUES 创建。不能证明安全的 SQL 明确拒绝。
 */
public final class DataScopeSqlRewriter {
	static String normalize(String value) {
		return value.replace("\"", "").toLowerCase(java.util.Locale.ROOT);
	}

	static ServiceException denied(String message) {
		return new ServiceException(ErrorCode.FORBIDDEN, message);
	}

	public String rewrite(Statement statement, DataScopeTable mapping, DataScopePolicy policy) {
		checkStructure(statement);
		if (statement instanceof PlainSelect plain) {
			Table table = checkSelect(plain, mapping);
			plain.setWhere(intersect(plain.getWhere(), condition(table, mapping, policy)));
		}
		else if (statement instanceof Update update) {
			checkTable(update.getTable(), mapping);
			Set<String> protectedColumns = Set.of(mapping.tenantColumn(), mapping.userColumn(),
				mapping.departmentColumn(), mapping.organizationColumn());
			if (update.getUpdateSets().stream().flatMap(set -> set.getColumns().stream())
				.anyMatch(column -> protectedColumns.contains(normalize(column.getColumnName())))) {
				throw denied("不允许修改租户或稳定归属字段");
			}
			update.setWhere(intersect(update.getWhere(), condition(update.getTable(), mapping, policy)));
		}
		else if (statement instanceof Delete delete) {
			checkTable(delete.getTable(), mapping);
			delete.setWhere(intersect(delete.getWhere(), condition(delete.getTable(), mapping, policy)));
		}
		else if (statement instanceof Insert insert) {
			checkTable(insert.getTable(), mapping);
			insert(insert, mapping, policy);
		}
		else {
			throw denied("受控 SQL 类型尚不支持");
		}
		return statement.toString();
	}

	SelectTemplate compile(Statement statement, DataScopeTable mapping) {
		checkStructure(statement);
		if (!(statement instanceof PlainSelect plain)) {
			throw denied("受控 SQL 类型尚不支持");
		}
		Table table = checkSelect(plain, mapping);
		Expression original = plain.getWhere();
		String marker = "__lx_scope_guard__";
		plain.setWhere(new Column(marker));
		String rendered = plain.toString();
		int position = rendered.indexOf(marker);
		if (position < 0 || position != rendered.lastIndexOf(marker)) {
			throw denied("受控 SQL 结构不确定");
		}
		String prefix = rendered.substring(0, position);
		String suffix = rendered.substring(position + marker.length());
		if (original != null) {
			prefix += "(" + original + ") AND (";
			suffix = ")" + suffix;
		}
		return new SelectTemplate(prefix, suffix, alias(table, mapping));
	}

	record SelectTemplate(String beforeScope, String afterScope, String alias) {
	}

	private void checkStructure(Statement statement) {
		String canonical = statement.toString();
		// 保守拒绝嵌套 SQL、CTE、连接、UPSERT 与返回子查询，包括同表子查询。
		if (canonical.matches("(?is).*\\b(WITH|UNION|INTERSECT|EXCEPT|JOIN|USING|RETURNING)\\b.*")
			|| canonical.matches("(?is).*\\bON\\s+CONFLICT\\b.*")
			|| count(canonical, "SELECT") != (statement instanceof Select ? 1 : 0)
			|| count(canonical, "FROM") > (statement instanceof Select || statement instanceof Delete ? 1 : 0)) {
			throw denied("受控 SQL 不支持连接、子查询、CTE 或 UPSERT，请使用单表用例");
		}
	}

	private Table checkSelect(PlainSelect plain, DataScopeTable mapping) {
		if (!(plain.getFromItem() instanceof Table table)) {
			throw denied("受控 SQL 类型尚不支持");
		}
		checkTable(table, mapping);
		if ((plain.getJoins() != null && !plain.getJoins().isEmpty())
			|| (plain.getIntoTables() != null && !plain.getIntoTables().isEmpty())) {
			throw denied("受控查询不支持连接或 SELECT INTO");
		}
		return table;
	}

	private String alias(Table table, DataScopeTable mapping) {
		String alias = table.getAlias() == null ? mapping.table() : table.getAlias().getName();
		if (!alias.matches("[a-zA-Z_][a-zA-Z0-9_]*")) {
			throw denied("受控表别名无效");
		}
		return alias;
	}

	private Expression condition(Table table, DataScopeTable mapping, DataScopePolicy policy) {
		return parse(conditionSql(alias(table, mapping), mapping, policy));
	}

	String conditionSql(String alias, DataScopeTable metadata, DataScopePolicy scopePolicy) {
		String prefix = alias + ".";
		List<String> scopes = new ArrayList<>();
		if (scopePolicy.all()) {
			scopes.add("1 = 1");
		}
		if (scopePolicy.self()) {
			scopes.add(prefix + metadata.userColumn() + " = " + scopePolicy.userId());
		}
		if (!scopePolicy.departmentIds().isEmpty()) {
			scopes.add(prefix + metadata.departmentColumn() + " IN (" + ids(scopePolicy.departmentIds()) + ")");
		}
		if (!scopePolicy.organizationIds().isEmpty()) {
			scopes.add(prefix + metadata.organizationColumn() + " IN (" + ids(scopePolicy.organizationIds()) + ")");
		}
		String scope = scopes.isEmpty() ? "1 = 0" : String.join(" OR ", scopes);
		// 即使使用 TenantIgnore，数据权限的 ALL 也不能越过当前租户。
		return prefix + metadata.tenantColumn() + " = " + scopePolicy.tenantId() + " AND (" + scope + ")";
	}

	private void insert(Insert insert, DataScopeTable metadata, DataScopePolicy scopePolicy) {
		if (!scopePolicy.permitsCreation()) {
			throw denied("当前操作不允许创建此归属的数据");
		}
		if (insert.getColumns() == null || insert.getValues() == null || insert.getConflictAction() != null) {
			throw denied("受控创建仅支持显式列 VALUES，不支持 UPSERT 或 INSERT SELECT");
		}
		ExpressionList<Column> columns = insert.getColumns();
		Set<String> ownership = Set.of(metadata.userColumn(), metadata.departmentColumn(),
				metadata.organizationColumn());
		if (columns.stream().anyMatch(column -> ownership.contains(normalize(column.getColumnName())))) {
			throw denied("创建归属必须由服务端赋予，不能提交所有者字段");
		}
		ExpressionList<?> expressions = insert.getValues().getExpressions();
		// 单行和多行 VALUES 均逐行补可信归属，保留已有 JDBC 占位符及顺序。
		List<ExpressionList<Expression>> rows = rows(expressions);
		int tenantIndex = -1;
		for (int index = 0; index < columns.size(); index++) {
			if (normalize(columns.get(index).getColumnName()).equals(metadata.tenantColumn())) {
				tenantIndex = index;
			}
		}
		for (ExpressionList<Expression> row : rows) {
			if (tenantIndex >= 0 && (!(row.get(tenantIndex) instanceof LongValue value)
				|| value.getValue() != scopePolicy.tenantId())) {
				throw denied("创建租户与认证主体不一致");
			}
			if (tenantIndex < 0) {
				row.add(new LongValue(scopePolicy.tenantId()));
			}
			row.add(new LongValue(scopePolicy.userId()));
			row.add(value(scopePolicy.primaryDepartmentId()));
			row.add(value(scopePolicy.primaryOrganizationId()));
		}
		if (tenantIndex < 0) {
			columns.add(new Column(metadata.tenantColumn()));
		}
		columns.add(new Column(metadata.userColumn()));
		columns.add(new Column(metadata.departmentColumn()));
		columns.add(new Column(metadata.organizationColumn()));
	}

	@SuppressWarnings("unchecked")
	private List<ExpressionList<Expression>> rows(ExpressionList<?> values) {
		if (values instanceof ParenthesedExpressionList<?>) {
			return List.of((ExpressionList<Expression>) values);
		}
		List<ExpressionList<Expression>> result = new ArrayList<>();
		for (Object row : values) {
			if (!(row instanceof ParenthesedExpressionList<?> list)) {
				throw denied("VALUES 行格式尚不支持");
			}
			result.add((ExpressionList<Expression>) list);
		}
		if (result.isEmpty()) {
			throw denied("创建数据不能为空");
		}
		return result;
	}

	private Expression value(Long id) {
		return id == null ? new NullValue() : new LongValue(id);
	}

	private void checkTable(Table table, DataScopeTable metadata) {
		if (table == null || table.getSchemaName() != null || !normalize(table.getName()).equals(metadata.table())) {
			throw denied("受控 SQL 表映射不一致或跨 schema");
		}
	}

	private Expression intersect(Expression original, Expression scope) {
		return original == null ? scope : parse("(" + original + ") AND (" + scope + ")");
	}

	private Expression parse(String expression) {
		try {
			return CCJSqlParserUtil.parseCondExpression(expression);
		}
		catch (Exception ex) {
			throw denied("无法安全构建数据权限条件");
		}
	}

	private long count(String text, String word) {
		return java.util.regex.Pattern.compile("\\b" + word + "\\b", java.util.regex.Pattern.CASE_INSENSITIVE)
			.matcher(text).results().count();
	}

	private String ids(Set<Long> ids) {
		return ids.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
	}
}
