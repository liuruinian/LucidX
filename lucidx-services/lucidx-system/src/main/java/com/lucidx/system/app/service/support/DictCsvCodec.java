package com.lucidx.system.app.service.support;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.ProtectedCsv;

/** 六列字典 CSV。保留每条记录的实际起始行号，兼容带 BOM 的 UTF-8 和字段内换行。 */
public final class DictCsvCodec {

	public static final int MAX_BYTES = 1024 * 1024;
	public static final int MAX_ROWS = 1000;
	public static final List<String> HEADER = List.of("typeCode", "label", "value", "sortNo", "status", "remark");

	private static final String EXPORT_HEADER = "\uFEFF" + HEADER.stream().map(ProtectedCsv::cell)
		.collect(Collectors.joining(",")) + "\r\n";

	private DictCsvCodec() {
	}

	public static List<String[]> parse(byte[] content) {
		return read(content).stream().map(row -> row.fields().toArray(String[]::new)).toList();
	}

	public static List<Row> read(byte[] content) {
		if (content == null || content.length == 0 || content.length > MAX_BYTES) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "CSV 文件不能为空且不能超过 1 MiB");
		}
		String text;
		try {
			text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
		}
		catch (CharacterCodingException failure) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "请使用 UTF-8 编码的 CSV 文件", failure);
		}
		if (text.indexOf('\0') >= 0) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "CSV 文件包含无效字符");
		}
		boolean exported = text.startsWith(EXPORT_HEADER);
		List<Row> records = parseRecords(text.startsWith("\uFEFF") ? text.substring(1) : text, exported);
		if (records.size() < 2) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "CSV 需要表头和至少一行数据");
		}
		List<String> header = records.getFirst().fields();
		for (int index = 0; index < HEADER.size(); index++) {
			if (!HEADER.get(index).equalsIgnoreCase(header.get(index).trim())) {
				throw new ServiceException(ErrorCode.PARAM_INVALID,
					"CSV 第 " + (index + 1) + " 列表头应为 " + HEADER.get(index));
			}
		}
		return List.copyOf(records.subList(1, records.size()));
	}

	public static byte[] render(List<String[]> rows) {
		StringBuilder out = new StringBuilder(EXPORT_HEADER);
		for (String[] row : rows) {
			for (int index = 0; index < HEADER.size(); index++) {
				if (index > 0) {
					out.append(',');
				}
				String value = index < row.length && row[index] != null ? row[index] : "";
				out.append(ProtectedCsv.cell(value.startsWith("'") ? "'" + value : value));
			}
			out.append("\r\n");
		}
		return out.toString().getBytes(StandardCharsets.UTF_8);
	}

	private static List<Row> parseRecords(String text, boolean exported) {
		List<Row> records = new ArrayList<>();
		List<String> fields = new ArrayList<>();
		StringBuilder field = new StringBuilder();
		int line = 1;
		int start = 1;
		boolean quoted = false;
		boolean closed = false;
		for (int index = 0; index <= text.length(); index++) {
			boolean end = index == text.length();
			char current = end ? '\n' : text.charAt(index);
			boolean paired = current == '\r' && index + 1 < text.length() && text.charAt(index + 1) == '\n';
			if (current == '"' && !end) {
				if (quoted && index + 1 < text.length() && text.charAt(index + 1) == '"') {
					field.append('"');
					index++;
				}
				else if (quoted) {
					quoted = false;
					closed = true;
				}
				else if (closed || !field.isEmpty()) {
					throw invalid(line, "双引号位置无效");
				}
				else {
					quoted = true;
				}
				continue;
			}
			boolean newline = current == '\n' || current == '\r';
			if (quoted) {
				if (end) {
					throw invalid(start, "引号未闭合");
				}
				field.append(current);
				if (paired) {
					field.append('\n');
				}
			}
			else if (newline || current == ',') {
				String value = field.toString();
				// 本系统导出会为公式类文本加前缀，原有前导单引号另行转义。
				if (exported && value.startsWith("'") && (value.startsWith("''")
						|| ProtectedCsv.cell(value.substring(1)).startsWith("\"'"))) {
					value = value.substring(1);
				}
				fields.add(value);
				field.setLength(0);
				closed = false;
				if (fields.size() > HEADER.size()) {
					throw invalid(start, "应为 6 列");
				}
				if (newline) {
					addRecord(records, fields, start);
					fields.clear();
					start = line + 1;
				}
			}
			else if (closed) {
				throw invalid(line, "结束引号后应为分隔符或换行");
			}
			else {
				field.append(current);
			}
			if (newline) {
				line++;
				if (paired) {
					index++;
				}
			}
		}
		return records;
	}

	private static void addRecord(List<Row> records, List<String> fields, int start) {
		if (fields.stream().allMatch(String::isBlank)) {
			return;
		}
		if (fields.size() != HEADER.size()) {
			throw invalid(start, "应为 6 列");
		}
		if (records.size() > MAX_ROWS) {
			throw invalid(start, "单次导入不能超过 1000 行");
		}
		records.add(new Row(start, fields));
	}

	private static ServiceException invalid(int line, String reason) {
		return new ServiceException(ErrorCode.PARAM_INVALID, "CSV 第 " + line + " 行" + reason);
	}

	public record Row(int line, List<String> fields) {
		public Row {
			fields = List.copyOf(fields);
		}
	}
}
