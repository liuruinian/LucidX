package com.lucidx.common.datascope;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 仅编码已经过字段策略投影的行。列和标题由服务端白名单提供，不接受任意表达式。
 */
public final class ProtectedCsv {
    private static final Pattern FORMULA = Pattern.compile("^[\\s\\uFEFF]*[=+\\-@].*", Pattern.DOTALL);

    private ProtectedCsv() {
    }

    public static byte[] encode(List<String> columns, Map<String, String> labels, List<Map<String, Object>> projectedRows) {
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append(columns.stream().map(column -> cell(labels.get(column))).collect(java.util.stream.Collectors.joining(","))).append("\r\n");
        for (var row : projectedRows)
            csv.append(columns.stream().map(column -> cell(row.get(column)))
                .collect(java.util.stream.Collectors.joining(","))).append("\r\n");
        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static String cell(Object value) {
        String text = value == null ? "" : value.toString();
        if (FORMULA.matcher(text).matches() || text.startsWith("\t") || text.startsWith("\r") || text.startsWith("\n")) text = "'" + text;
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }
}
