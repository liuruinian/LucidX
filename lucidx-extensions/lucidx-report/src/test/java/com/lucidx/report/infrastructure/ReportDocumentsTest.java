package com.lucidx.report.infrastructure;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.List;

import com.lucidx.common.core.ServiceException;
import com.lucidx.report.domain.ReportDocument;
import com.lucidx.report.domain.ReportDocument.Format;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportDocumentsTest {
	private final ReportDocuments documents = new ReportDocuments("");

	private final ReportDocument report = new ReportDocument(
		"Invoices",
		List.of("Reference", "Amount"),
		List.of(List.of("REF-001", "345.00"))
	);

	@Test
	void excelAndWordContainRealTablesWithTheSelectedColumnOrder() throws Exception {
		byte[] excel = this.documents.write(Format.XLSX, this.report);
		try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(excel))) {
			XSSFSheet sheet = book.getSheetAt(0);
			assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Reference");
			assertThat(sheet.getRow(1).getCell(1).getStringCellValue()).isEqualTo("345.00");
		}

		byte[] word = this.documents.write(Format.DOCX, this.report);
		try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(word))) {
			assertThat(doc.getParagraphs().getFirst().getText()).isEqualTo("Invoices");
			XWPFTable table = doc.getTables().getFirst();
			assertThat(table.getRow(0).getCell(1).getText()).isEqualTo("Amount");
			assertThat(table.getRow(1).getCell(0).getText()).isEqualTo("REF-001");
		}
	}

	@Test
	void pdfRepeatsHeadersAndPaginatesWithoutLosingLongText() throws Exception {
		ReportDocument many = new ReportDocument("Sales", List.of("Number", "Contact"), Collections.nCopies(
			110, List.of("REF-002", "x".repeat(112) + "@example.org")
		));

		try (PDDocument document = Loader.loadPDF(this.documents.write(Format.PDF, many))) {
			String text = new PDFTextStripper().getText(document);
			assertThat(document.getNumberOfPages()).isGreaterThan(1);
			assertThat(text.split("Number", -1)).hasSize(document.getNumberOfPages() + 1);
			assertThat(text.split("REF-002", -1)).hasSize(111);
			assertThat(text.split("@example.org", -1)).hasSize(111);
		}
	}

	@Test
	void missingOrIncompatibleFontsFailBeforeAnyPartialResponse() {
		ReportDocument chinese = new ReportDocument("订阅台账", List.of("单号"), List.of());
		assertThatThrownBy(() -> this.documents.write(Format.PDF, chinese)).isInstanceOf(ServiceException.class);

		ReportDocuments missing = new ReportDocuments("missing-font.ttf");
		assertThatThrownBy(() -> missing.write(Format.PDF, this.report)).isInstanceOf(ServiceException.class);
	}

	@Test
	void isFontPathValidPermitsDefaultAndRejectsParentTraversal() {
		assertThat(new ReportProperties("").isFontPathValid()).isTrue();
		assertThat(new ReportProperties("fonts/demo.ttf").isFontPathValid()).isTrue();
		assertThat(new ReportProperties("fonts/../demo.ttf").isFontPathValid()).isFalse();
		assertThat(new ReportProperties("../demo.ttf").isFontPathValid()).isFalse();
	}
}
