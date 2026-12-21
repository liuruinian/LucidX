package com.lucidx.system.domain.model.entity;
import com.lucidx.common.storage.ObjectKey;

public record FileObject(
    long id,
    ObjectKey objectKey,
    String fileName,
    String mediaType,
    long byteSize,
    String sha256
) {
    @Override
    public String toString() {
        return "FileObject[id=" + id + "]";
    }
}
