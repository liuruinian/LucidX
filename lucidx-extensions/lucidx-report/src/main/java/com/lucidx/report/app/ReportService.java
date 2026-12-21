package com.lucidx.report.app;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.Semaphore;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.extension.ExtensionAccess;
import com.lucidx.report.ReportFields;
import com.lucidx.report.domain.Ledger;
import com.lucidx.report.domain.LedgerLine;
import com.lucidx.report.domain.ReportDocument;
import com.lucidx.report.domain.ReportLayout;

@Transactional
public class ReportService {
    private final Semaphore exports = new Semaphore(2);

    private final ExtensionAccess access;

    private final FieldGuard fields;

    private final Ledger ledger;

    private final ReportDocument.Renderer renderer;

    public ReportService(
        ExtensionAccess access,
        FieldGuard fields,
        Ledger ledger,
        ReportDocument.Renderer renderer
    ) {
        this.access = access;
        this.fields = fields;
        this.ledger = ledger;
        this.renderer = renderer;
    }

    @Audited(operation = "system:report:design", targetType = "REPORT", fromResult = true)
    public long publish(Design command) {
        var actor = access.creator("system:report:design");
        var columns = command.columns().stream()
            .map(column -> new ReportLayout.Column(column.field(), column.label()))
            .toList();
        var design = new ReportLayout(command.title(), columns);
        long id = IdGenerator.nextId();
        ledger.publish(id, design, actor.userId());
        return id;
    }

    @Audited(operation = ReportFields.RECORD, targetType = "LEDGER", fromResult = true)
    public long record(Entry entry) {
        var actor = access.creator(ReportFields.RECORD);
        if (entry.email() != null) {
            ReportProjection.requireEmailWrite(fields, actor);
        }
        var line = new LedgerLine(entry.reference(), entry.category(), entry.bookedOn(), entry.amount(), entry.email());
        long id = IdGenerator.nextId();
        ledger.record(id, line, actor.userId());
        return id;
    }

    @Audited(operation = ReportFields.LIST, targetType = "REPORT", targetIndex = -1)
    public List<Summary> list() {
        access.require(ReportFields.LIST);
        return ledger.designs().stream()
            .map(item -> new Summary(item.id(), item.title()))
            .toList();
    }

    @Audited(operation = ReportFields.LIST, targetType = "REPORT_PREVIEW")
    public Preview preview(long id, LocalDate from, LocalDate to) {
        var result = project(id, from, to, false);
        return new Preview(result.title(), result.headers(), result.rows());
    }

    @Audited(operation = ReportFields.EXPORT, targetType = "REPORT_EXPORT")
    public byte[] export(long id, Format format, LocalDate from, LocalDate to) {
        access.require(ReportFields.EXPORT);
        if (!exports.tryAcquire()) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "报表导出繁忙，请稍后再试");
        }
        try {
            var result = project(id, from, to, true);
            return renderer.write(ReportDocument.Format.valueOf(format.name()), result);
        } finally {
            exports.release();
        }
    }

    private ReportDocument project(long id, LocalDate from, LocalDate to, boolean exporting) {
        var actor = access.require(ReportFields.LIST);
        if (from != null && to != null && to.isBefore(from)) {
            throw ServiceException.paramInvalid("截止日期不能早于开始日期");
        }
        var design = ledger.layout(id, exporting)
            .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND));
        var lines = ledger.lines(from, to, exporting);
        var projection = new ReportProjection(fields, actor, exporting);
        return projection.project(design, lines);
    }

    public record Column(
        @NotBlank String field,
        @NotBlank @Size(max = 18) String label
    ) {
    }

    public record Design(
        @NotBlank @Size(max = 60) String title,
        @NotNull @Size(min = 1, max = 5) List<@NotNull @Valid Column> columns
    ) {
    }

    public record Entry(
        @NotBlank @Size(max = 32) String reference,
        @NotBlank @Size(max = 32) String category,
        @NotNull LocalDate bookedOn,
        @NotNull BigDecimal amount,
        @Size(max = 160) String email
    ) {
    }

    public record Summary(
        long id,
        String title
    ) {
    }

    public record Preview(
        String title,
        List<String> headers,
        List<List<String>> rows
    ) {
    }

    public enum Format {
        XLSX,
        PDF,
        DOCX
    }
}
