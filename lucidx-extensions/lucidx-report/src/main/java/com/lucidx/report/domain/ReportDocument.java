package com.lucidx.report.domain;
import java.util.List;

/** 只装载经过数据范围、字段保护和列选择的结果。不同格式共享同一投影。 */
public record ReportDocument(
    String title,
    List<String> headers,
    List<List<String>> rows
) {
    public enum Format {
        XLSX,
        PDF,
        DOCX
    }

    public interface Renderer {
        byte[] write(Format format, ReportDocument report);
    }
}
