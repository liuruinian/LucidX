package com.lucidx.report.domain;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface Ledger {
    void publish(long id, ReportLayout layout, long actor);

    List<Summary> designs();

    Optional<ReportLayout> layout(long id, boolean exporting);

    void record(long id, LedgerLine line, long actor);

    List<LedgerLine> lines(LocalDate from, LocalDate to, boolean exporting);

    record Summary(
        long id,
        String title
    ) {
    }
}
