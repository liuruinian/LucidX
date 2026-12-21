package com.lucidx.system.app.service;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.concurrent.Semaphore;

import jakarta.validation.Validator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.io.ImportBatch;
import com.lucidx.common.io.RowError;
import com.lucidx.common.io.SheetFormat;
import com.lucidx.common.io.SheetLimits;
import com.lucidx.common.io.TabularData;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.system.app.service.support.SaasAccess;
import com.lucidx.system.domain.gateway.AssetExportGateway;

@Service
@ConditionalOnProperty(name = "lucidx.business.asset.enabled", havingValue = "true")
public class AssetExchangeService {
    private static final String IMPORT = "system:asset:import";

    private static final String CREATE = "system:asset:create";

    private static final String EXPORT = "system:asset:export";

    private static final String LIST = "system:asset:list";

    private static final SheetLimits LIMITS = new SheetLimits(4 * 1024 * 1024, 501, 16, 2048);

    private static final int PAGE_SIZE = 200;

    private static final int MAX_CANDIDATES = 10_000;

    private final Semaphore jobs = new Semaphore(2);

    private final SaasAccess access;

    private final FieldGuard fields;

    private final Validator validator;

    private final AssetCommandService commands;

    private final AssetExportGateway assets;

    public AssetExchangeService(
        SaasAccess access,
        FieldGuard fields,
        Validator validator,
        AssetCommandService commands,
        AssetExportGateway assets
    ) {
        this.access = access;
        this.fields = fields;
        this.validator = validator;
        this.commands = commands;
        this.assets = assets;
    }

    @Transactional
    @Audited(operation = IMPORT, targetType = "ASSET", targetIndex = -1, countResult = true)
    public int importSheet(SheetFormat format, InputStream source) {
        if (!access.require(IMPORT).permitsCreation() || !access.require(CREATE).permitsCreation()) {
            throw new ServiceException(ErrorCode.FORBIDDEN);
        }

        acquire();
        try {
            var batch = ImportBatch.read(
                format,
                source,
                LIMITS,
                List.of(AssetSheet.BASIC, AssetSheet.WITH_EMAIL),
                "code",
                (number, values) -> AssetSheet.parse(number, values, validator)
            );
            if (!batch.errors().isEmpty()) {
                throw new AssetImportRejected(batch.errors(), null);
            }
            // 表头对整张表生效，即使邮箱单元格为空也视作显式提交。
            var submitted = batch.rows().getFirst().command().submitted();
            fields.requireWritable(IMPORT, submitted);
            fields.requireWritable(CREATE, submitted);

            for (var row : batch.rows()) {
                insert(row);
            }
            return batch.total();
        } catch (IOException failure) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "文件无效或超限，请使用至多 500 条的 CSV 或单表 XLSX", failure);
        } finally {
            jobs.release();
        }
    }

    @Transactional
    @Audited(operation = EXPORT, targetType = "ASSET", targetIndex = -1, countResult = true)
    public int exportSheet(SheetFormat format, OutputStream output) {
        access.require(LIST);
        access.require(EXPORT);
        acquire();
        try {
            var projection = AssetSheet.restrict(fields.policy(LIST), fields.policy(EXPORT));
            var exporter = new Exporter(projection);
            TabularData.write(format, output, AssetSheet.headers(projection), exporter);
            return exporter.written;
        } catch (IOException failure) {
            throw new ServiceException(ErrorCode.SYSTEM_ERROR, "生成资产导出文件失败", failure);
        } finally {
            jobs.release();
        }
    }

    private void acquire() {
        if (!jobs.tryAcquire()) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "数据交换繁忙，请稍后再试");
        }
    }

    private void insert(AssetSheet.InputRow row) {
        try {
            commands.create(row.command());
        } catch (ServiceException failure) {
            if (failure.getCode() != ErrorCode.CONFLICT.getCode()) {
                throw failure;
            }
            throw new AssetImportRejected(List.of(new RowError(row.number(), "编号冲突，整批未写入")), failure);
        }
    }

    private final class Exporter implements TabularData.Rows {
        private final FieldPolicySnapshot projection;

        private int written;

        private Exporter(FieldPolicySnapshot projection) {
            this.projection = projection;
        }

        @Override
        public void writeTo(TabularData.Sink rows) throws IOException {
            long after = 0;
            int scanned = 0;
            while (true) {
                List<Long> ids = assets.listedAfter(after, PAGE_SIZE);
                if (ids.isEmpty()) {
                    return;
                }
                scanned += ids.size();
                if (scanned > MAX_CANDIDATES) {
                    throw new ServiceException(ErrorCode.OPERATION_REJECTED, "单次导出最多检查 10000 条资产");
                }
                for (var asset : assets.exportable(ids)) {
                    rows.accept(AssetSheet.project(asset, fields, projection));
                    written++;
                }
                // 即使当前整页被导出权限过滤掉，也必须按列表游标推进。
                after = ids.getLast();
            }
        }
    }
}
