package com.lucidx.report.domain;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import com.lucidx.common.core.ServiceException;

/** 设计器只能排列和命名已声明的字段，不能提交 SQL、公式或模板。 */
public record ReportLayout(
    String title,
    List<Column> columns
) {
    private static final Set<String> FIELDS = Set.of("reference", "category", "bookedOn", "amount", "email");

    private static final Pattern TEXT = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N} ._（）()-]{0,59}");

    public ReportLayout {
        if (!validText(title, 60) || columns == null || columns.isEmpty() || columns.size() > FIELDS.size()) {
            throw ServiceException.paramInvalid("报表标题或列数无效");
        }
        var names = new HashSet<String>();
        var labels = new HashSet<String>();
        for (Column column : columns) {
            if (column == null || !names.add(column.field()) || !labels.add(column.label())) {
                throw ServiceException.paramInvalid("字段或标题为空或重复");
            }
        }
        if (!names.contains("reference")) {
            throw ServiceException.paramInvalid("请保留单号列");
        }
        columns = List.copyOf(columns);
    }

    static boolean validText(String text, int limit) {
        return text != null && text.length() <= limit && text.equals(text.strip()) && TEXT.matcher(text).matches();
    }

    public record Column(
        String field,
        String label
    ) {
        public Column {
            if (field == null || !FIELDS.contains(field) || !validText(label, 18)) {
                throw ServiceException.paramInvalid("报表字段或列标题不合法");
            }
        }
    }
}
