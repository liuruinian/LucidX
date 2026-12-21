package com.lucidx.system.app.vo;
import com.lucidx.system.domain.model.entity.FileObject;

public record FileVO(
    long id,
    String fileName,
    String mediaType,
    long byteSize,
    String sha256
) {
    public static FileVO from(FileObject file) {
        return new FileVO(file.id(), file.fileName(), file.mediaType(), file.byteSize(), file.sha256());
    }
}
