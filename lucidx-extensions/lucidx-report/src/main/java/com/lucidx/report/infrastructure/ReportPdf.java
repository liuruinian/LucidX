package com.lucidx.report.infrastructure;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.report.domain.ReportDocument;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/** 按字体实际宽度换行，跨页时重绘标题和列名。字体路径仅取自受信任的启动配置。 */
final class ReportPdf {
	private static final float MARGIN = 32;

	private static final float FONT_SIZE = 10;

	private static final float LINE_HEIGHT = 14;

	private static final float PADDING = 6;

	private static final PDRectangle PAPER = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());

	private final PDFont font;

	private final float width;

	private ReportPdf(PDFont font, int columns) {
		this.font = font;
		this.width = (PAPER.getWidth() - 2 * MARGIN) / columns;
	}

	static void write(String path, ReportDocument report, OutputStream output) throws IOException {
		try (PDDocument doc = new PDDocument()) {
			ReportPdf writer = new ReportPdf(font(path, doc), report.headers().size());
			writer.pages(doc, report);
			doc.save(output);
		}
		catch (IllegalArgumentException encoding) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "PDF 字体无法显示全部文本，请配置支持对应文字的 TTF", encoding);
		}
	}

	private static PDFont font(String path, PDDocument doc) throws IOException {
		if (path.isBlank()) {
			return new PDType1Font(Standard14Fonts.FontName.HELVETICA);
		}
		Path file = Path.of(path);
		if (!file.isAbsolute() || !Files.isRegularFile(file) || Files.size(file) > 32L * 1024 * 1024) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "请配置可读取的 TTF 字体绝对路径，文件不得超过 32 MiB");
		}
		try (InputStream stream = Files.newInputStream(file)) {
			return PDType0Font.load(doc, stream);
		}
	}

	private void pages(PDDocument doc, ReportDocument report) throws IOException {
		ReportPdf.Row header = layout(report.headers());
		int index = 0;
		do {
			PDPage page = new PDPage(PAPER);
			doc.addPage(page);
			try (PDPageContentStream canvas = new PDPageContentStream(doc, page)) {
				float top = PAPER.getHeight() - MARGIN;
				float size = Math.min(16, (PAPER.getWidth() - MARGIN * 2) * 1000 / this.font
						.getStringWidth(report.title()));
				text(canvas, report.title(), MARGIN, top - 16, size);
				float positionY = draw(canvas, header, top - 32, true);
				int first = index;
				while (index < report.rows().size()) {
					ReportPdf.Row row = layout(report.rows().get(index));
					if (positionY - row.height() < MARGIN) {
						if (index == first) {
							throw new ServiceException(ErrorCode.OPERATION_REJECTED, "单行无法放入 PDF 页面");
						}
						break;
					}
					positionY = draw(canvas, row, positionY, false);
					index++;
				}
				text(canvas, Integer.toString(doc.getNumberOfPages()), PAPER.getWidth() - MARGIN - 16, 15, FONT_SIZE);
			}
		} while (index < report.rows().size());
	}

	private Row layout(List<String> values) throws IOException {
		List<List<String>> cells = new ArrayList<List<String>>();
		int lines = 1;
		for (String value : values) {
			List<String> cell = wrap(value);
			cells.add(cell);
			lines = Math.max(lines, cell.size());
		}
		return new Row(cells, lines * LINE_HEIGHT + 2 * PADDING);
	}

	private List<String> wrap(String value) throws IOException {
		List<String> lines = new ArrayList<String>();
		StringBuilder line = new StringBuilder();
		float occupied = 0;
		for (int offset = 0; offset < value.length();) {
			int point = value.codePointAt(offset);
			float advance = this.font.getStringWidth(Character.toString(point)) * FONT_SIZE / 1000;
			if (!line.isEmpty() && occupied + advance > this.width - 2 * PADDING) {
				lines.add(line.toString());
				line.setLength(0);
				occupied = 0;
			}
			line.appendCodePoint(point);
			occupied += advance;
			offset += Character.charCount(point);
		}
		lines.add(line.toString());
		return lines;
	}

	private float draw(PDPageContentStream canvas, Row row, float positionY, boolean header) throws IOException {
		if (header) {
			canvas.setNonStrokingColor(0.9f, 0.93f, 0.96f);
			canvas.addRect(MARGIN, positionY - row.height(), PAPER.getWidth() - 2 * MARGIN, row.height());
			canvas.fill();
		}
		float positionX = MARGIN;
		for (List<String> lines : row.cells()) {
			float baseline = positionY - PADDING - FONT_SIZE;
			for (String line : lines) {
				text(canvas, line, positionX + PADDING, baseline, FONT_SIZE);
				baseline -= LINE_HEIGHT;
			}
			positionX += this.width;
		}
		canvas.setStrokingColor(0.8f);
		canvas.moveTo(MARGIN, positionY - row.height());
		canvas.lineTo(positionX, positionY - row.height());
		canvas.stroke();
		return positionY - row.height();
	}

	private void text(PDPageContentStream canvas, String value, float positionX, float positionY,
			float size) throws IOException {
		canvas.setNonStrokingColor(0.1f);
		canvas.beginText();
		canvas.setFont(this.font, size);
		canvas.newLineAtOffset(positionX, positionY);
		canvas.showText(value);
		canvas.endText();
	}

	private record Row(
		List<List<String>> cells,
		float height
	) {
	}
}
