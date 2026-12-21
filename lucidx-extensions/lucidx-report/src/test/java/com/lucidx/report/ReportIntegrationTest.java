package com.lucidx.report;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.DataScopePolicyProvider;
import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.permission.FieldAccess.Read;
import com.lucidx.common.permission.FieldPolicyProvider;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.common.report.autoconfigure.ReportAutoConfiguration;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.extension.fixture.ExtensionHost;
import com.lucidx.report.adapter.web.ReportController;
import com.lucidx.report.app.ReportService.Column;
import com.lucidx.report.app.ReportService.Design;
import com.lucidx.report.app.ReportService.Entry;
import com.lucidx.report.app.ReportService.Format;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportIntegrationTest {
    private static final List<String> GRANTS = List.of(
        "system:report:list",
        "system:report:design",
        "system:report:record",
        "system:report:export"
    );

    private static final Design DESIGN = new Design("Invoices", List.of(
        new Column("reference", "Number"),
        new Column("email", "Contact"),
        new Column("amount", "Value")
    ));

    @Test
    void previewAndExportIntersectDataAndFieldGrantsAndDenyCrossTenantRequests() {
        var read = new AtomicReference<>(Read.MASKED);
        var export = new AtomicReference<>(Read.RAW);
        var fields = new AtomicReference<>("system:report:field:email");
        FieldPolicyProvider provider = operation -> {
            var access = operation.endsWith(":export") ? export.get() : read.get();
            var grants = Map.of(fields.get(), new FieldAccess(access, true));
            return new FieldPolicySnapshot(TenantContextHolder.tenantId(), 3101L, 1L, operation, grants);
        };
        ExtensionHost.enabled("report", ReportAutoConfiguration.class)
            .withBean(FieldPolicyProvider.class, () -> provider)
            .run(context -> {
                assertThat(context).hasNotFailed().hasSingleBean(ReportController.class);
                var reports = context.getBean(ReportController.class);
                long id = ExtensionHost.as(8100, 3101, GRANTS, () -> reports.publish(DESIGN).data());
                var date = LocalDate.of(2026, 3, 1);
                var line = new Entry("INV-42", "Service", date, new BigDecimal("302.50"), "owner@example.org");
                var unrelated = new Entry("OTHER", "Service", date, BigDecimal.TEN, null);
                ExtensionHost.as(8100, 3101, GRANTS, () -> reports.record(line));
                ExtensionHost.as(8100, 3102, GRANTS, () -> reports.record(unrelated));
                ExtensionHost.as(8200, 3101, GRANTS, () -> reports.record(unrelated));

                var preview = ExtensionHost.as(8100, 3101, GRANTS, () -> reports.preview(id, null, null).data());
                assertThat(preview.headers()).containsExactly("Number", "Contact", "Value");
                assertThat(preview.rows()).hasSize(1);
                assertThat(preview.rows().getFirst().get(1)).contains("*").doesNotContain("owner");
                assertThat(preview.rows().getFirst().getLast()).isEqualTo("302.50");
                assertThat(ExtensionHost.as(8100, 3101, GRANTS, () -> reports.preview(id, date.plusDays(1), null).data().rows()))
                    .isEmpty();
                assertThatThrownBy(() -> ExtensionHost.as(8100, 3101, GRANTS, () -> reports.preview(id, date, date.minusDays(1))))
                    .isInstanceOf(ServiceException.class);
                assertThatThrownBy(() -> ExtensionHost.as(8200, 3101, GRANTS, () -> reports.preview(id, null, null)))
                    .isInstanceOf(ServiceException.class);
                assertThatThrownBy(() -> ExtensionHost.as(8100, 3102, GRANTS, () -> reports.preview(id, null, null)))
                    .isInstanceOf(ServiceException.class);

                for (Format format : Format.values()) {
                    assertThatThrownBy(() -> ExtensionHost.as(8200, 3101, GRANTS, () -> reports.export(id, format, null, null)))
                        .isInstanceOf(ServiceException.class);
                    assertThatThrownBy(() -> ExtensionHost.as(8100, 3101, List.of("system:report:list"),
                        () -> reports.export(id, format, null, null)))
                        .isInstanceOf(AccessDeniedException.class);
                }

                assertThat(pdf(reports, id)).contains("INV-42", "302.50", "*").doesNotContain("owner", "OTHER");
                read.set(Read.RAW);
                export.set(Read.MASKED);
                assertThat(pdf(reports, id)).contains("*").doesNotContain("owner");
                export.set(Read.HIDDEN);
                assertThat(pdf(reports, id)).doesNotContain("Contact", "owner", "@");
                export.set(Read.RAW);
                assertThat(pdf(reports, id)).contains("owner@example.org");

                fields.set("system:report:field:other");
                assertThatThrownBy(() -> ExtensionHost.as(8100, 3101, GRANTS, () -> reports.record(line)))
                    .isInstanceOf(ServiceException.class)
                    .hasMessageContaining("无权修改");
                assertThat(ExtensionHost.as(8100, 3101, GRANTS, () -> reports.list().data())).hasSize(1);
            });
    }

    @Test
    void recordRejectsAnOtherwiseWritableSnapshotFromAnotherUser() {
        FieldPolicyProvider provider = operation -> new FieldPolicySnapshot(
            8400L, 5000L, 1L, operation, Map.of(ReportFields.EMAIL, new FieldAccess(Read.RAW, true))
        );
        ExtensionHost.enabled("report", ReportAutoConfiguration.class)
            .withBean(FieldPolicyProvider.class, () -> provider)
            .run(context -> {
                var reports = context.getBean(ReportController.class);
                var line = new Entry("OTHER-1", "Test", LocalDate.of(2026, 1, 1), BigDecimal.ONE, "a@example.org");

                assertThatThrownBy(() -> ExtensionHost.as(8400, 4100, GRANTS, () -> reports.record(line)))
                    .isInstanceOf(ServiceException.class)
                    .hasMessageContaining("主体不一致");
            });
    }

    @Test
    void exportRequiresIntersectionOfBothRowScopesRegardlessOfWhichOneIsWider() {
        var broader = new AtomicReference<>(ReportFields.LIST);
        DataScopePolicyProvider permissions = operation -> {
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            var user = Long.parseLong(authentication.getName());
            boolean all = operation.equals(broader.get());
            return new DataScopePolicy(8500L, user, 1L, operation, all, true, Set.of(), Set.of(), null, null);
        };
        ExtensionHost.enabled("report", ReportAutoConfiguration.class)
            .withBean("ranges", DataScopePolicyProvider.class, () -> permissions, bean -> bean.setPrimary(true))
            .run(context -> {
                var reports = context.getBean(ReportController.class);
                long id = ExtensionHost.as(8500, 7, GRANTS, () -> reports.publish(DESIGN).data());
                var date = LocalDate.of(2026, 3, 1);
                var mine = new Entry("SCOPED", "Service", date, BigDecimal.ONE, null);
                var other = new Entry("HIDDEN", "Service", date, BigDecimal.TEN, null);
                ExtensionHost.as(8500, 7, GRANTS, () -> reports.record(mine));
                ExtensionHost.as(8500, 8, GRANTS, () -> reports.record(other));

                assertThat(ExtensionHost.as(8500, 7, GRANTS, () -> reports.preview(id, null, null).data().rows())).hasSize(2);
                for (String operation : List.of(ReportFields.LIST, ReportFields.EXPORT)) {
                    broader.set(operation);
                    var response = ExtensionHost.as(8500, 7, GRANTS, () -> reports.export(id, Format.PDF, null, null));
                    try (var document = Loader.loadPDF(response.getBody())) {
                        var text = new PDFTextStripper().getText(document);
                        assertThat(text).contains("SCOPED").doesNotContain("HIDDEN");
                    }
                }
            });
    }

    private static String pdf(ReportController reports, long id) throws Exception {
        var response = ExtensionHost.as(8100, 3101, GRANTS, () -> reports.export(id, Format.PDF, null, null));
        assertThat(response.getHeaders().getCacheControl()).contains("no-store");
        try (var document = Loader.loadPDF(response.getBody())) {
            return new PDFTextStripper().getText(document);
        }
    }
}
