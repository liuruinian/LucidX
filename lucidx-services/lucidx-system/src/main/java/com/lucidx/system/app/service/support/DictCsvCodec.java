package com.lucidx.system.app.service.support;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 字典 CSV 编解码器。
 *
 * <p>只处理本模块固定的六列格式，避免为简单导入导出引入额外依赖；支持引号、转义引号、
 * 字段内逗号与换行。导出使用 UTF-8 BOM，Excel 打开不乱码。</p>
 */
public final class DictCsvCodec {

    public static final List<String> HEADER = List.of("typeCode", "label", "value", "sortNo", "status", "remark");

    private DictCsvCodec() {
    }

    public static List<String[]> parse(byte[] content) {
        if (content == null || content.length == 0) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "CSV 文件内容不能为空");
        }
        String text = new String(content, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        List<List<String>> records = parseRecords(text);
        if (records.isEmpty()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "CSV 文件没有数据");
        }
        List<String> header = records.get(0);
        if (header.size() != HEADER.size()) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "CSV 表头必须为: " + String.join(",", HEADER));
        }
        for (int i = 0; i < HEADER.size(); i++) {
            if (!HEADER.get(i).equalsIgnoreCase(header.get(i).trim())) {
                throw new ServiceException(ErrorCode.PARAM_INVALID,
                        "CSV 第 " + (i + 1) + " 列表头应为 " + HEADER.get(i));
            }
        }
        List<String[]> rows = new ArrayList<>();
        for (int i = 1; i < records.size(); i++) {
            List<String> record = records.get(i);
            if (record.stream().allMatch(String::isBlank)) {
                continue;
            }
            if (record.size() != HEADER.size()) {
                throw new ServiceException(ErrorCode.PARAM_INVALID,
                        "CSV 第 " + (i + 1) + " 行列数不正确，应为 " + HEADER.size() + " 列");
            }
            rows.add(record.toArray(String[]::new));
        }
        if (rows.size() > 1000) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "CSV 单次导入不能超过 1000 行");
        }
        return rows;
    }

    public static byte[] render(List<String[]> rows) {
        StringBuilder out = new StringBuilder("\uFEFF");
        out.append(String.join(",", HEADER)).append("\r\n");
        for (String[] row : rows) {
            List<String> values = new ArrayList<>(HEADER.size());
            for (int i = 0; i < HEADER.size(); i++) {
                values.add(escape(i < row.length ? row[i] : ""));
            }
            out.append(String.join(",", values)).append("\r\n");
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static List<List<String>> parseRecords(String text) {
        List<List<String>> records = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        boolean fieldStarted = false;
        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            if (inQuotes) {
                if (current == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(current);
                }
                continue;
            }
            if (current == ',') {
                row.add(field.toString());
                field.setLength(0);
                fieldStarted = false;
            } else if (current == '\n' || current == '\r') {
                row.add(field.toString());
                records.add(row);
                row = new ArrayList<>();
                field.setLength(0);
                fieldStarted = false;
                if (current == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
            } else if (current == '"' && !fieldStarted && field.length() == 0) {
                inQuotes = true;
                fieldStarted = true;
            } else {
                field.append(current);
                fieldStarted = true;
            }
        }
        if (inQuotes) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "CSV 存在未闭合的引号");
        }
        if (fieldStarted || field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString());
            records.add(row);
        }
        return records;
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
