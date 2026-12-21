package com.lucidx.common.io;
import java.io.BufferedWriter;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.PushbackReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.function.BiConsumer;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.QuoteMode;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * 按行处理一张表。行号从 1 开始，首行由调用方核对字段。读取关闭输入，输出由调用方管理。
 */
public final class TabularData {
    private static final CSVFormat CSV = CSVFormat.RFC4180.builder()
        .setQuoteMode(QuoteMode.ALL)
        .get();

    private TabularData() {
    }

    public static void read(
        SheetFormat format,
        InputStream source,
        SheetLimits limits,
        BiConsumer<Integer, List<String>> consumer
    ) throws IOException {
        Objects.requireNonNull(consumer);
        try (var input = new BoundedInput(source, limits.maxBytes())) {
            switch (format) {
                case CSV -> readCsv(input, limits, consumer);
                case XLSX -> ExcelRows.read(input, limits, consumer);
            }
        }
    }

    public static void write(SheetFormat format, OutputStream output, List<String> headers, Rows source) throws IOException {
        if (headers.isEmpty()) {
            throw new IllegalArgumentException("表头不能为空");
        }
        switch (format) {
            case CSV -> writeCsv(output, headers, source);
            case XLSX -> writeExcel(output, headers, source);
        }
    }

    private static void readCsv(
        InputStream input,
        SheetLimits limits,
        BiConsumer<Integer, List<String>> consumer
    ) throws IOException {
        var decoder = StandardCharsets.UTF_8.newDecoder();
        var reader = new PushbackReader(new InputStreamReader(input, decoder));
        int first = reader.read();
        if (first != -1 && first != '\ufeff') {
            reader.unread(first);
        }

        try (var parser = CSV.parse(reader)) {
            for (var record : parser) {
                if (record.getRecordNumber() > limits.maxRows() || record.size() > limits.maxColumns()) {
                    throw new IOException("表格行数或列数超限");
                }
                List<String> row = record.toList();
                for (var cell : row) {
                    checkCell(cell, limits);
                }
                consumer.accept((int) record.getRecordNumber(), List.copyOf(row));
            }
        } catch (UncheckedIOException error) {
            throw new IOException("CSV 无效或超出文件限制", error.getCause());
        }
    }

    private static void writeCsv(OutputStream output, List<String> headers, Rows source) throws IOException {
        var writer = new BufferedWriter(new OutputStreamWriter(output, StandardCharsets.UTF_8));
        writer.write('\ufeff');
        var printer = new CSVPrinter(writer, CSV);
        Sink sink = row -> {
            checkWidth(headers, row);
            for (var cell : row) {
                printer.print(asCsvText(cell));
            }
            printer.println();
        };
        sink.accept(headers);
        source.writeTo(sink);
        printer.flush();
    }

    private static void writeExcel(OutputStream output, List<String> headers, Rows source) throws IOException {
        try (var workbook = new SXSSFWorkbook(100)) {
            workbook.setCompressTempFiles(true);
            var sheet = workbook.createSheet("Sheet1");
            Sink sink = values -> {
                checkWidth(headers, values);
                var row = sheet.createRow(sheet.getLastRowNum() + 1);
                for (int index = 0; index < values.size(); index++) {
                    row.createCell(index).setCellValue(values.get(index));
                }
            };
            sink.accept(headers);
            source.writeTo(sink);
            workbook.write(output);
        }
    }

    private static void checkWidth(List<String> headers, List<String> row) throws IOException {
        if (row.size() != headers.size()) {
            throw new IOException("导出行与表头列数不一致");
        }
    }

    private static String asCsvText(String cell) {
        for (int index = 0; index < cell.length(); index++) {
            char ch = cell.charAt(index);
            if (Character.isISOControl(ch) || "=+-@＝＋－＠".indexOf(ch) >= 0) {
                return "'" + cell;
            }
            if (!Character.isWhitespace(ch) && !Character.isSpaceChar(ch) && Character.getType(ch) != Character.FORMAT) {
                break;
            }
        }
        return cell;
    }

    static void checkCell(String value, SheetLimits limits) throws IOException {
        if (value.length() > limits.maxChars() || value.indexOf('\0') >= 0) {
            throw new IOException("单元格超长或存在非法字符");
        }
    }

    @FunctionalInterface
    public interface Rows {
        void writeTo(Sink rows) throws IOException;
    }

    @FunctionalInterface
    public interface Sink {
        void accept(List<String> cells) throws IOException;
    }

    private static final class BoundedInput extends FilterInputStream {
        private int remaining;

        private BoundedInput(InputStream source, int limit) {
            super(source);
            remaining = limit;
        }

        @Override
        public int read() throws IOException {
            int value = in.read();
            if (value >= 0) {
                consume(1);
            }
            return value;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            int count = in.read(bytes, offset, Math.min(remaining + 1, length));
            if (count > 0) {
                consume(count);
            }
            return count;
        }

        private void consume(int count) throws IOException {
            if (count > remaining) {
                throw new IOException("表格文件超限");
            }
            remaining -= count;
        }
    }
}
