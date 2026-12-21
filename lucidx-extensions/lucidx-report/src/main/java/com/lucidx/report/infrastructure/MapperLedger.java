package com.lucidx.report.infrastructure;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import tools.jackson.databind.json.JsonMapper;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.report.domain.Ledger;
import com.lucidx.report.domain.LedgerLine;
import com.lucidx.report.domain.ReportLayout;
import com.lucidx.report.infrastructure.mapper.ReportMapper;

public class MapperLedger implements Ledger {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ReportMapper mapper;

    public MapperLedger(ReportMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void publish(long id, ReportLayout layout, long actor) {
        String payload = JSON.writeValueAsString(layout);
        if (mapper.publish(id, layout.title(), payload, Long.toString(actor)) != 1) {
            throw new IllegalStateException("报表定义写入失败");
        }
    }

    @Override
    public List<Summary> designs() {
        return mapper.designs();
    }

    @Override
    public Optional<ReportLayout> layout(long id, boolean exporting) {
        String contents = mapper.layout(id);
        if (contents == null || (exporting && mapper.exportable(id) != 1)) {
            return Optional.empty();
        }
        return Optional.of(JSON.readValue(contents, ReportLayout.class));
    }

    @Override
    public void record(long id, LedgerLine line, long actor) {
        try {
            if (mapper.record(id, line, Long.toString(actor)) != 1) {
                throw new IllegalStateException("台账明细写入失败");
            }
        } catch (DuplicateKeyException duplicate) {
            throw new ServiceException(ErrorCode.CONFLICT, "单号已经登记", duplicate);
        }
    }

    @Override
    public List<LedgerLine> lines(LocalDate from, LocalDate to, boolean exporting) {
        var candidates = mapper.candidates(from, to);
        if (candidates.isEmpty()) {
            return List.of();
        }
        if (candidates.size() > 500) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "每次最多 500 条，请缩小日期范围");
        }
        return exporting ? mapper.export(candidates) : mapper.preview(candidates);
    }
}
