package com.lucidx.system.infrastructure.typehandler;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.postgresql.util.PGobject;

/**
 * PostgreSQL JSONB 与 Java String 的互转。
 *
 * <p>不能直接用字符串 setString：PG 驱动会把参数当 varchar，写入 jsonb 列时报类型不匹配。
 * 这里显式构造 {@link PGobject}，读取时取 {@code getValue()}。</p>
 */
public class JsonbTypeHandler extends BaseTypeHandler<String> {

	@Override
	public void setNonNullParameter(PreparedStatement ps, int parameterIndex, String parameter, JdbcType jdbcType)
		throws SQLException {
		PGobject object = new PGobject();
		object.setType("jsonb");
		object.setValue(parameter);
		ps.setObject(parameterIndex, object);
	}

	@Override
	public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
		Object value = rs.getObject(columnName);
		return value == null ? null : value.toString();
	}

	@Override
	public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
		Object value = rs.getObject(columnIndex);
		return value == null ? null : value.toString();
	}

	@Override
	public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
		Object value = cs.getObject(columnIndex);
		return value == null ? null : value.toString();
	}
}
