package com.lucidx.system.app.service;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Semaphore;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.system.app.service.support.SaasAccess;
import com.lucidx.system.app.vo.FileDownload;
import com.lucidx.system.app.vo.FileVO;
import com.lucidx.system.domain.gateway.FileCleanupGateway;
import com.lucidx.system.domain.gateway.FileGateway;
import com.lucidx.system.domain.model.entity.FileObject;
import com.lucidx.system.domain.model.entity.FileUpload;

@Service
@ConditionalOnProperty(name = "lucidx.storage.enabled", havingValue = "true")
public class FileService {
    private final SaasAccess access;

    private final FileGateway files;

    private final FileCleanupGateway cleanup;

    private final ObjectStore store;

    // 同时限制解码图片的堆峰值与上传意图所需的嵌套数据库连接。
    private final Semaphore uploads = new Semaphore(2);

    public FileService(SaasAccess access, FileGateway files, FileCleanupGateway cleanup, ObjectStore store) {
        this.access = access;
        this.files = files;
        this.cleanup = cleanup;
        this.store = store;
    }

    @Transactional(readOnly = true)
    public PageResult<FileVO> page(PageQuery query) {
        access.require("system:file:list");
        var result = files.page(query);
        var output = result.records().stream()
            .map(FileVO::from)
            .toList();
        return PageResult.of(output, result.total(), query);
    }

    @Transactional
    @Audited(operation = "system:file:upload", targetType = "FILE", fromResult = true)
    public FileVO upload(String fileName, String contentType, long size, InputStream source) {
        var actor = access.require("system:file:upload");
        if (!actor.permitsCreation()) {
            throw new ServiceException(ErrorCode.FORBIDDEN);
        }
        if (!uploads.tryAcquire()) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "上传繁忙，请稍后重试");
        }
        try {
            var upload = FileUpload.read(fileName, contentType, size, source);
            var key = ObjectKey.generate(actor.tenantId());
            var file = new FileObject(IdGenerator.nextId(), key, fileName, contentType, size, upload.sha256());

            cleanup.stage(key, actor.userId());
            // 删除意图在外层提交前不可见。上传、元数据或审计失败后数据库回滚会恢复这条清理记录。
            cleanup.confirm(key, actor.userId());
            try (var content = upload.open()) {
                store.put(key, contentType, size, content);
            }
            files.insert(file, actor.userId());
            return FileVO.from(file);
        } catch (IOException failure) {
            throw new ServiceException(ErrorCode.SYSTEM_ERROR, "存储写入失败", failure);
        } finally {
            uploads.release();
        }
    }

    @Transactional
    @Audited(operation = "system:file:download", targetType = "FILE")
    public FileDownload download(long id) {
        access.require("system:file:download");
        var file = files.forDownload(id);
        if (file.byteSize() < 1 || file.byteSize() > FileUpload.MAX_BYTES) {
            throw new ServiceException(ErrorCode.SYSTEM_ERROR, "文件元数据无效");
        }

        try (var source = store.open(file.objectKey())) {
            byte[] bytes = source.readNBytes((int) file.byteSize() + 1);
            if (bytes.length != file.byteSize() || !file.sha256().equals(FileUpload.sha256(bytes))) {
                throw new ServiceException(ErrorCode.SYSTEM_ERROR, "文件完整性检查失败");
            }
            return new FileDownload(FileVO.from(file), bytes);
        } catch (IOException failure) {
            throw new ServiceException(ErrorCode.SYSTEM_ERROR, "存储读取失败", failure);
        }
    }

    @Transactional
    @Audited(operation = "system:file:delete", targetType = "FILE")
    public void delete(long id) {
        var actor = access.require("system:file:delete");
        var file = files.delete(id);
        cleanup.scheduleRemoval(file.objectKey(), actor.userId());
    }
}
