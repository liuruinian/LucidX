package com.lucidx.common.io;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.zip.ZipFile;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.eventusermodel.XSSFReader;

/**
 * 只读取单表数据。先限制 ZIP 展开量，再以事件方式解析单元格，不解析样式、公式及链接。
 */
final class ExcelRows {
    private static final int MAX_ENTRIES = 256;

    private static final int MAX_EXPANDED_BYTES = 32 * 1024 * 1024;

    private final SheetLimits limits;

    private final XMLInputFactory xml = XMLInputFactory.newDefaultFactory();

    private final List<String> strings = new ArrayList<>();

    private ExcelRows(SheetLimits limits) {
        this.limits = limits;
        xml.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        xml.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        xml.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
    }

    static void read(InputStream input, SheetLimits limits, BiConsumer<Integer, List<String>> consumer) throws IOException {
        Path file = Files.createTempFile("lucidx-sheet-", ".xlsx");
        try {
            Files.copy(input, file, StandardCopyOption.REPLACE_EXISTING);
            checkArchive(file);
            try (var book = OPCPackage.open(file.toFile(), PackageAccess.READ)) {
                new ExcelRows(limits).readSheet(new XSSFReader(book), consumer);
            }
        } catch (OpenXML4JException | XMLStreamException | NumberFormatException | ArithmeticException error) {
            throw new IOException("XLSX 格式无效", error);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void checkArchive(Path file) throws IOException {
        try (var zip = new ZipFile(file.toFile())) {
            if (zip.size() > MAX_ENTRIES) {
                throw new IOException("工作簿部件过多");
            }

            var names = new HashSet<String>();
            var entries = zip.entries();
            byte[] buffer = new byte[8192];
            int total = 0;
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (!names.add(name) || name.endsWith(".bin") || name.contains("externallinks/")
                    || name.startsWith("/") || name.contains("..") || name.contains("\\")) {
                    throw new IOException("工作簿包含重复或不允许的部件");
                }
                try (var stream = zip.getInputStream(entry)) {
                    int size;
                    while ((size = stream.read(buffer)) != -1) {
                        total += size;
                        if (total > MAX_EXPANDED_BYTES) {
                            throw new IOException("工作簿解压后超限");
                        }
                    }
                }
            }
        }
    }

    private void readSheet(XSSFReader workbook, BiConsumer<Integer, List<String>> consumer)
        throws IOException, XMLStreamException, OpenXML4JException {
        try (var shared = workbook.getSharedStringsData()) {
            if (shared != null) {
                parse(shared, this::readStrings);
            }
        }
        var sheets = workbook.getSheetsData();
        if (!sheets.hasNext()) {
            throw new IOException("缺少工作表");
        }
        try (var sheet = sheets.next()) {
            if (sheets.hasNext()) {
                throw new IOException("仅支持单工作表");
            }
            parse(sheet, reader -> readRows(reader, consumer));
        }
    }

    private void parse(InputStream stream, DocumentAction action) throws XMLStreamException, IOException {
        var reader = xml.createXMLStreamReader(stream);
        try {
            action.read(reader);
        } finally {
            reader.close();
        }
    }

    private void readStrings(XMLStreamReader reader) throws XMLStreamException, IOException {
        int maximum = Math.min(limits.maxRows() * limits.maxColumns(), 250_000);
        while (reader.hasNext()) {
            if (next(reader) == XMLStreamConstants.START_ELEMENT && reader.getLocalName().equals("si")) {
                if (strings.size() >= maximum) {
                    throw new IOException("工作簿共享字符串数量超限");
                }
                strings.add(text(reader, "si"));
            }
        }
    }

    private void readRows(XMLStreamReader reader, BiConsumer<Integer, List<String>> consumer) throws XMLStreamException, IOException {
        int previous = 0;
        while (reader.hasNext()) {
            if (next(reader) != XMLStreamConstants.START_ELEMENT || !"row".equals(reader.getLocalName())) {
                continue;
            }
            String reference = reader.getAttributeValue(null, "r");
            int row = reference == null ? previous + 1 : Integer.parseInt(reference);
            if (row <= previous || row > limits.maxRows()) {
                throw new IOException("行号重复、倒序或超限");
            }
            previous = row;
            consumer.accept(row, readRow(reader, row));
        }
    }

    private List<String> readRow(XMLStreamReader reader, int row) throws IOException, XMLStreamException {
        var cells = new ArrayList<String>();
        while (reader.hasNext()) {
            int event = next(reader);
            if (event == XMLStreamConstants.END_ELEMENT && "row".equals(reader.getLocalName())) {
                return List.copyOf(cells);
            }
            if (event != XMLStreamConstants.START_ELEMENT || !"c".equals(reader.getLocalName())) {
                continue;
            }

            String reference = reader.getAttributeValue(null, "r");
            int column = reference == null ? cells.size() : column(reference, row);
            if (column < cells.size() || column >= limits.maxColumns()) {
                throw new IOException("列号重复、倒序或超限");
            }
            while (cells.size() < column) {
                cells.add("");
            }
            String type = reader.getAttributeValue(null, "t");
            String value = typed(type, text(reader, "c"));
            TabularData.checkCell(value, limits);
            cells.add(value);
        }
        throw new IOException("表格行不完整");
    }

    private int column(String reference, int row) throws IOException {
        if (!reference.matches("[A-Z]{1,3}[1-9][0-9]{0,6}")) {
            throw new IOException("单元格坐标无效");
        }
        var position = new CellReference(reference);
        if (position.getRow() != row - 1) {
            throw new IOException("单元格与行号不一致");
        }
        return position.getCol();
    }

    private String typed(String type, String raw) throws IOException {
        if (type == null || "n".equals(type)) {
            if (raw.isEmpty()) {
                return "";
            }
            var number = new BigDecimal(raw).stripTrailingZeros();
            if (Math.abs((long) number.scale()) > limits.maxChars()) {
                throw new IOException("单元格数值超限");
            }
            return number.toPlainString();
        }
        return switch (type) {
            case "s" -> {
                int index = Integer.parseInt(raw);
                if (index < 0 || index >= strings.size()) {
                    throw new IOException("共享字符串索引无效");
                }
                yield strings.get(index);
            }
            case "inlineStr", "str", "d" -> raw;
            case "b" -> switch (raw) {
                case "1", "true" -> "true";
                case "0", "false" -> "false";
                default -> throw new IOException("布尔值无效");
            };
            default -> throw new IOException("不支持的单元格类型");
        };
    }

    private String text(XMLStreamReader reader, String end) throws XMLStreamException, IOException {
        StringBuilder value = new StringBuilder();
        while (reader.hasNext()) {
            int event = next(reader);
            if (event == XMLStreamConstants.END_ELEMENT && reader.getLocalName().equals(end)) {
                return value.toString();
            }
            if (event != XMLStreamConstants.START_ELEMENT) {
                continue;
            }
            String name = reader.getLocalName();
            if (name.equals("v") || name.equals("t")) {
                value.append(reader.getElementText());
                if (value.length() > limits.maxChars()) {
                    throw new IOException("单元格文本超限");
                }
            }
        }
        throw new IOException("单元格不完整");
    }

    private int next(XMLStreamReader reader) throws XMLStreamException, IOException {
        int event = reader.next();
        if (event == XMLStreamConstants.DTD || event == XMLStreamConstants.ENTITY_REFERENCE
            || event == XMLStreamConstants.START_ELEMENT && "f".equals(reader.getLocalName())) {
            throw new IOException("不接受 DTD、外部实体或公式");
        }
        return event;
    }

    @FunctionalInterface
    private interface DocumentAction {
        void read(XMLStreamReader reader) throws XMLStreamException, IOException;
    }
}
