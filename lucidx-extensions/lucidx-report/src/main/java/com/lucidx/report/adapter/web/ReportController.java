package com.lucidx.report.adapter.web;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.lucidx.common.core.R;
import com.lucidx.report.app.ReportService;

@RestController
@RequestMapping("/system/report")
public class ReportController {
    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:report:design')")
    public R<Long> publish(@Valid @RequestBody ReportService.Design design) {
        return R.ok(reports.publish(design));
    }

    @PostMapping("/entries")
    @PreAuthorize("hasAuthority('system:report:record')")
    public R<Long> record(@Valid @RequestBody ReportService.Entry entry) {
        return R.ok(reports.record(entry));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('system:report:list')")
    public R<List<ReportService.Summary>> list() {
        return R.ok(reports.list());
    }

    @GetMapping("/{id}/preview")
    @PreAuthorize("hasAuthority('system:report:list')")
    public R<ReportService.Preview> preview(
        @PathVariable long id,
        @RequestParam(required = false) LocalDate from,
        @RequestParam(required = false) LocalDate to
    ) {
        return R.ok(reports.preview(id, from, to));
    }

    @GetMapping("/{id}/export")
    @PreAuthorize("hasAuthority('system:report:list') and hasAuthority('system:report:export')")
    public ResponseEntity<byte[]> export(
        @PathVariable long id,
        @RequestParam ReportService.Format format,
        @RequestParam(required = false) LocalDate from,
        @RequestParam(required = false) LocalDate to
    ) {
        String type = switch (format) {
            case XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case PDF -> "application/pdf";
        };
        String name = "report-" + id + "." + format.name().toLowerCase(Locale.ROOT);
        byte[] body = reports.export(id, format, from, to);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .header(HttpHeaders.CONTENT_TYPE, type)
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + name)
            .header("X-Content-Type-Options", "nosniff")
            .body(body);
    }
}
