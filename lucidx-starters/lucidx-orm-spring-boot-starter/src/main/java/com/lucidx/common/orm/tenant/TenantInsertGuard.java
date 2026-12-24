package com.lucidx.common.orm.tenant;

import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.insert.Insert;
import net.sf.jsqlparser.statement.select.Values;

/**
 * 校验显式 tenant_id 只能使用当前可信租户的字面量。
 *
 * <p>参数化值在该拦截阶段无法证明与租户上下文一致，因此失败关闭；业务插入应省略
 * tenant_id，由租户拦截器从上下文补写。
 */
public final class TenantInsertGuard {

	private TenantInsertGuard() {
	}

	public static void validate(Insert insert, long tenantId) {
		if (TenantIgnoreStatements.shouldIgnoreCurrent()) {
			return;
		}
		ExpressionList<Column> columns = insert.getColumns();
		if (columns == null || columns.isEmpty()) {
			return;
		}
		int tenantIndex = -1;
		for (int index = 0; index < columns.size(); index++) {
			if ("tenant_id".equalsIgnoreCase(columns.get(index).getColumnName())) {
				if (tenantIndex >= 0) {
					throw denied();
				}
				tenantIndex = index;
			}
		}
		if (tenantIndex < 0) {
			return;
		}
		if (insert.getValues() == null) {
			throw denied();
		}
		Values values = insert.getValues();
		validateValues(values.getExpressions(), tenantIndex, tenantId);
	}

	private static void validateValues(ExpressionList<?> expressions, int tenantIndex, long tenantId) {
		if (expressions instanceof ParenthesedExpressionList<?> singleRow) {
			validateRow(singleRow, tenantIndex, tenantId);
			return;
		}
		for (Object value : expressions) {
			if (!(value instanceof ParenthesedExpressionList<?> row)) {
				throw denied();
			}
			validateRow(row, tenantIndex, tenantId);
		}
	}

	private static void validateRow(List<?> row, int tenantIndex, long tenantId) {
		if (tenantIndex >= row.size() || !(row.get(tenantIndex) instanceof LongValue value)
				|| value.getValue() != tenantId) {
			throw denied();
		}
	}

	private static ServiceException denied() {
		return new ServiceException(ErrorCode.CROSS_TENANT_DENIED,
				"显式 tenant_id 必须与当前可信租户一致；请省略该列由平台补写");
	}
}
