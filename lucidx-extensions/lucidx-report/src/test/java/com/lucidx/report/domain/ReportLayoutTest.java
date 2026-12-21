package com.lucidx.report.domain;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.lucidx.common.core.ServiceException;
import com.lucidx.report.domain.ReportLayout.Column;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportLayoutTest {
    @Test
    void requiresReferenceAndRejectsUnknownDuplicateAndExpressionColumns() {
        var reference = new Column("reference", "单号");
        var amount = new Column("amount", "本期金额");
        var duplicate = new Column("email", "单号");
        var design = new ReportLayout("部门月报", List.of(amount, reference));

        assertThat(design.columns()).containsExactly(amount, reference);
        assertThatThrownBy(() -> new ReportLayout("越权", List.of(amount)))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new ReportLayout("重复", List.of(reference, reference)))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new ReportLayout("超限", Collections.nCopies(6, reference)))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new Column("password_hash", "凭据"))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new Column("email", "=FORMULA()"))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new ReportLayout("同名列", List.of(reference, duplicate)))
            .isInstanceOf(ServiceException.class);
    }

    @Test
    void amountsAreExactAndDatesAndIdentifiersMustBeValid() {
        var date = LocalDate.of(2026, 1, 1);
        var line = new LedgerLine("P-3", "订阅", date, new BigDecimal("32.10"), null);

        assertThat(line.cells().get("amount")).isEqualTo("32.10");
        assertThat(line.cells().get("bookedOn")).isEqualTo("2026-01-01");
        assertThatThrownBy(() -> new LedgerLine("=A2", "订阅", date, BigDecimal.ONE, null))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new LedgerLine("T2", "订阅", date, new BigDecimal("0.001"), null))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new LedgerLine("T2", "订阅", date, BigDecimal.TEN, "wrong"))
            .isInstanceOf(ServiceException.class);
    }
}
