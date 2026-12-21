package com.lucidx.report.app;
import java.util.List;
import java.util.Objects;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.permission.FieldAccess.Read;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.report.ReportFields;
import com.lucidx.report.domain.LedgerLine;
import com.lucidx.report.domain.ReportDocument;
import com.lucidx.report.domain.ReportLayout;

final class ReportProjection {
    private final FieldGuard fields;

    private final FieldPolicySnapshot policy;

    ReportProjection(FieldGuard fields, DataScopePolicy actor, boolean exporting) {
        this.fields = fields;
        var listed = policyFor(fields, actor, ReportFields.LIST);
        if (exporting) {
            var exported = policyFor(fields, actor, ReportFields.EXPORT);
            var visible = listed.access(ReportFields.EMAIL).read();
            var allowed = exported.access(ReportFields.EMAIL).read();
            this.policy = visible == Read.HIDDEN || allowed == Read.RAW ? listed : exported;
        } else {
            this.policy = listed;
        }
    }

    ReportDocument project(ReportLayout layout, List<LedgerLine> lines) {
        boolean hideEmail = policy.access(ReportFields.EMAIL).read() == Read.HIDDEN;
        var columns = layout.columns().stream()
            .filter(column -> !hideEmail || !column.field().equals("email"))
            .toList();
        var headers = columns.stream()
            .map(ReportLayout.Column::label)
            .toList();
        var rows = lines.stream()
            .map(line -> row(columns, line))
            .toList();
        return new ReportDocument(layout.title(), headers, rows);
    }

    private List<String> row(List<ReportLayout.Column> columns, LedgerLine line) {
        var visible = fields.project(line.cells(), ReportFields.DEFINITIONS, policy);
        return columns.stream()
            .map(column -> Objects.toString(visible.get(column.field()), ""))
            .toList();
    }

    static void requireEmailWrite(FieldGuard fields, DataScopePolicy actor) {
        var snapshot = policyFor(fields, actor, ReportFields.RECORD);
        if (!snapshot.access(ReportFields.EMAIL).writable()) {
            throw new ServiceException(ErrorCode.FORBIDDEN, "无权修改报表邮箱");
        }
    }

    private static FieldPolicySnapshot policyFor(FieldGuard fields, DataScopePolicy actor, String operation) {
        var current = fields.policy(operation);
        if (current.access(ReportFields.EMAIL).privileged() && !actor.userId().equals(current.userId())) {
            throw new ServiceException(ErrorCode.FORBIDDEN, "报表字段主体不一致");
        }
        return current;
    }
}
