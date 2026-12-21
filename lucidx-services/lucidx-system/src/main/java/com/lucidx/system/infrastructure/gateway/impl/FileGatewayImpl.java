package com.lucidx.system.infrastructure.gateway.impl;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.LxDataScopeInnerInterceptor;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.storage.ObjectKey;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.domain.gateway.FileGateway;
import com.lucidx.system.domain.model.entity.FileObject;
import com.lucidx.system.infrastructure.dataobject.FileObjectDO;
import com.lucidx.system.infrastructure.mapper.FileObjectMapper;

@Component
@ConditionalOnProperty(name = "lucidx.storage.enabled", havingValue = "true")
public class FileGatewayImpl implements FileGateway {
    private final FileObjectMapper mapper;

    public FileGatewayImpl(FileObjectMapper mapper, LxDataScopeInnerInterceptor requiredInterceptor) {
        this.mapper = mapper;
    }

    @Override
    public void insert(FileObject file, long actor) {
        if (file.objectKey().tenantId() != TenantContextHolder.tenantId() || mapper.insert(file, Long.toString(actor)) != 1) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED, "文件元数据未写入");
        }
    }

    @Override
    public PageResult<FileObject> page(PageQuery query) {
        var page = mapper.page(new Page<>(query.getPageNum(), query.getPageSize()));
        var files = page.getRecords().stream()
            .map(this::requireVisible)
            .toList();
        return PageResult.of(files, page.getTotal(), query);
    }

    @Override
    public FileObject forDownload(long id) {
        return requireVisible(mapper.forDownload(id));
    }

    @Override
    public FileObject delete(long id) {
        var file = requireVisible(mapper.forRemoval(id));
        if (mapper.delete(id) != 1) {
            throw new ServiceException(ErrorCode.NOT_FOUND);
        }
        return file;
    }

    private FileObject requireVisible(FileObjectDO row) {
        if (row == null) {
            throw new ServiceException(ErrorCode.NOT_FOUND);
        }
        var key = new ObjectKey(row.getObjectKey());
        if (key.tenantId() != TenantContextHolder.tenantId()) {
            throw new ServiceException(ErrorCode.NOT_FOUND);
        }
        return new FileObject(row.getId(), key, row.getFileName(), row.getMediaType(), row.getByteSize(), row.getSha256());
    }
}
