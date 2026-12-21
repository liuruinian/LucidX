package com.lucidx.report.infrastructure;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.io.SheetFormat;
import com.lucidx.common.io.TabularData;
import com.lucidx.report.domain.ReportDocument;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

public final class ReportDocuments implements ReportDocument.Renderer {
	private final String fontPath;

	public ReportDocuments(String fontPath) {
		this.fontPath = fontPath;
	}

	@Override
	public byte[] write(ReportDocument.Format format, ReportDocument report) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try {
			switch (format) {
				case XLSX -> excel(report, bytes);
				case DOCX -> word(report, bytes);
				case PDF -> ReportPdf.write(this.fontPath, report, bytes);
			}
			return bytes.toByteArray();
		}
		catch (IOException failure) {
			throw new ServiceException(ErrorCode.SYSTEM_ERROR, "报表生成失败，请检查导出配置", failure);
		}
	}

	private void excel(ReportDocument report, ByteArrayOutputStream bytes) throws IOException {
		TabularData.write(SheetFormat.XLSX, bytes, report.headers(), sink -> {
			for (List<String> row : report.rows()) {
				sink.accept(row);
			}
		});
	}

	private void word(ReportDocument report, ByteArrayOutputStream bytes) throws IOException {
		try (XWPFDocument doc = new XWPFDocument()) {
			XWPFRun title = doc.createParagraph().createRun();
			title.setBold(true);
			title.setFontSize(16);
			title.setText(report.title());
			XWPFTable table = doc.createTable(1, report.headers().size());
			table.setWidth("100%");
			XWPFTableRow header = table.getRow(0);
			header.setRepeatHeader(true);
			for (int index = 0; index < report.headers().size(); index++) {
				XWPFTableCell cell = header.getCell(index);
				cell.setColor("E6EDF3");
				cell.setText(report.headers().get(index));
			}
			for (List<String> values : report.rows()) {
				XWPFTableRow row = table.createRow();
				row.setCantSplitRow(true);
				for (int index = 0; index < values.size(); index++) {
					row.getCell(index).setText(values.get(index));
				}
			}
			doc.write(bytes);
		}
	}
}
