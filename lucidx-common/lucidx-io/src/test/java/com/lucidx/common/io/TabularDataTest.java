package com.lucidx.common.io;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TabularDataTest {
    private static final List<String> HEADERS = List.of("code", "name", "notes");

    private static final SheetLimits LIMITS = new SheetLimits(524_288, 100, 5, 120);

    @ParameterizedTest
    @EnumSource(SheetFormat.class)
    void streamsQuotedMultilineValuesAndEmptyCellsWithoutClosingTheDestination(SheetFormat format) throws IOException {
        var output = new ByteArrayOutputStream();
        var values = List.of("001", "中文, \"展示\"", "第一行\n第二行");
        var blank = List.of("002", "", "保留");

        TabularData.write(format, output, HEADERS, rows -> {
            rows.accept(values);
            rows.accept(blank);
        });
        var rows = new ArrayList<List<String>>();
        TabularData.read(format, new ByteArrayInputStream(output.toByteArray()), LIMITS, (index, row) -> {
            assertThat(index).isEqualTo(rows.size() + 1);
            rows.add(row);
        });

        assertThat(rows).containsExactly(HEADERS, values, blank);
    }

    @Test
    void escapesCsvFormulasIncludingLeadingWhitespaceAndFullWidthOperators() throws IOException {
        var output = new ByteArrayOutputStream();
        var dangerous = List.of("=cmd()", "+200", "-1", "@ref", "   =A1", "\t=cmd", "\r=cmd", "\n", "＝x", "＋x", "－x", "＠x");

        TabularData.write(SheetFormat.CSV, output, List.of("name"), row -> {
            for (String value : dangerous) {
                row.accept(List.of(value));
            }
        });

        var parsed = new ArrayList<String>();
        TabularData.read(SheetFormat.CSV, new ByteArrayInputStream(output.toByteArray()), LIMITS,
            (line, row) -> parsed.add(row.getFirst()));
        assertThat(parsed).hasSize(dangerous.size() + 1);
        assertThat(parsed.subList(1, parsed.size())).allSatisfy(value -> assertThat(value).startsWith("'"));
    }

    @Test
    void refusesFormulaCellsOtherWorksheetsAndMalformedOfficeFiles() throws IOException {
        try (var book = new XSSFWorkbook()) {
            var sheet = book.createSheet();
            sheet.createRow(0).createCell(0).setCellFormula("1+2");

            reject(SheetFormat.XLSX, bytes(book), LIMITS);
            sheet.getRow(0).getCell(0).setBlank();
            book.createSheet();
            reject(SheetFormat.XLSX, bytes(book), LIMITS);
        }
        reject(SheetFormat.XLSX, "not-a-workbook".getBytes(StandardCharsets.UTF_8), LIMITS);
    }

    @Test
    void failsClosedOnInvalidUtf8MalformedQuotesAndEveryConfiguredLimit() {
        reject(SheetFormat.CSV, new byte[]{(byte) 0xc3, 0x28}, LIMITS);
        reject(SheetFormat.CSV, input("\"unclosed"), LIMITS);
        reject(SheetFormat.CSV, input("a,b\n001,abc"), new SheetLimits(6, 10, 4, 10));
        reject(SheetFormat.CSV, input("a\nb\nc"), new SheetLimits(80, 2, 4, 10));
        reject(SheetFormat.CSV, input("a,b,c"), new SheetLimits(80, 2, 2, 10));
        reject(SheetFormat.CSV, input("abcdef"), new SheetLimits(80, 2, 2, 5));
    }

    @Test
    void readsExcelSharedStringsNumbersBooleansAndSparseRowsInOrder() throws IOException {
        byte[] encoded;
        try (var book = new XSSFWorkbook()) {
            var row = book.createSheet().createRow(1);
            row.createCell(0).setCellValue("001");
            row.createCell(2).setCellValue(42);
            row.createCell(3).setCellValue(true);
            encoded = bytes(book);
        }

        var count = new AtomicInteger();
        TabularData.read(SheetFormat.XLSX, new ByteArrayInputStream(encoded), LIMITS, (index, row) -> {
            assertThat(index).isEqualTo(2);
            assertThat(row).containsExactly("001", "", "42", "true");
            count.incrementAndGet();
        });

        assertThat(count.get()).isOne();
        reject(SheetFormat.XLSX, encoded, new SheetLimits(128, 2, 4, 32));
        reject(SheetFormat.XLSX, encoded, new SheetLimits(524_288, 2, 3, 32));
        reject(SheetFormat.XLSX, encoded, new SheetLimits(524_288, 1, 5, 32));
    }

    private void reject(SheetFormat format, byte[] bytes, SheetLimits limits) {
        var input = new ByteArrayInputStream(bytes);

        assertThatThrownBy(() -> TabularData.read(format, input, limits, (index, row) -> {
            assertThat(row).isNotNull();
        })).isInstanceOf(IOException.class);
    }

    private byte[] input(String content) {
        return content.getBytes(StandardCharsets.UTF_8);
    }

    private byte[] bytes(XSSFWorkbook workbook) throws IOException {
        var output = new ByteArrayOutputStream();
        workbook.write(output);
        return output.toByteArray();
    }
}
