package com.lucidx.system.domain.gateway;
import com.lucidx.common.dto.PageQuery;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.FileObject;

public interface FileGateway {
    void insert(FileObject file, long actor);

    PageResult<FileObject> page(PageQuery query);

    FileObject forDownload(long id);

    FileObject delete(long id);
}
