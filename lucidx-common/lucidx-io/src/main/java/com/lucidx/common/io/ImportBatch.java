package com.lucidx.common.io;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 限额内先校验全部行，存在错误时不交付任何待写记录。业务层负责鉴权与事务性持久化。
 */
public record ImportBatch<T>(
	int total,
	List<T> rows,
	List<RowError> errors
) {
	public ImportBatch {
		rows = List.copyOf(rows);
		errors = List.copyOf(errors);
		if (errors.isEmpty() ? total < 1 || total != rows.size() : !rows.isEmpty()) {
			throw new IllegalArgumentException("导入结果不能包含部分成功记录");
		}
	}

	public static <T> ImportBatch<T> read(
		SheetFormat format,
		InputStream source,
		SheetLimits limits,
		List<List<String>> acceptedHeaders,
		String uniqueKey,
		RowParser<T> parser
	) throws IOException {
		ImportBatch.Validation<T> validation = new Validation<>(acceptedHeaders, uniqueKey, parser);
		TabularData.read(format, source, limits, validation::row);
		return validation.result();
	}

	@FunctionalInterface
	public interface RowParser<T> {
		T parse(int number, Map<String, String> cells) throws InvalidRow;
	}

	private static final class Validation<T> {
		private final List<List<String>> acceptedHeaders;

		private final String uniqueKey;

		private final RowParser<T> parser;

		private final Set<String> keys = new HashSet<>();

		private final List<T> valid = new ArrayList<>();

		private final List<RowError> errors = new ArrayList<>();

		private List<String> headers = List.of();

		private int total;

		private Validation(List<List<String>> acceptedHeaders, String uniqueKey, RowParser<T> parser) {
			this.acceptedHeaders = acceptedHeaders;
			this.uniqueKey = uniqueKey;
			this.parser = parser;
		}

		private void row(int number, List<String> cells) {
			if (number == 1) {
				if (this.acceptedHeaders.contains(cells) && cells.contains(this.uniqueKey)
						&& new HashSet<>(cells).size() == cells.size()) {
					this.headers = cells;
				}
				return;
			}

			this.total++;
			if (this.headers.isEmpty()) {
				return;
			}
			if (this.headers.size() != cells.size()) {
				this.errors.add(new RowError(number, "列数与表头不匹配"));
				return;
			}
			Map<String, String> values = new HashMap<String, String>();
			for (int index = 0; index < this.headers.size(); index++) {
				values.put(this.headers.get(index), cells.get(index));
			}
			String key = values.get(this.uniqueKey);
			if (key.isBlank() || !this.keys.add(key)) {
				this.errors.add(new RowError(number, "业务键为空或在文件中重复"));
				return;
			}
			try {
				this.valid.add(Objects.requireNonNull(this.parser.parse(number, Map.copyOf(values))));
			}
			catch (InvalidRow error) {
				this.errors.add(new RowError(number, error.getMessage()));
			}
		}

		private ImportBatch<T> result() {
			if (this.headers.isEmpty()) {
				this.errors.add(new RowError(1, "缺少允许的表头"));
			}
			else if (this.total == 0) {
				this.errors.add(new RowError(2, "缺少数据行"));
			}
			return new ImportBatch<>(this.total, this.errors.isEmpty() ? this.valid : List.of(), this.errors);
		}
	}
}
