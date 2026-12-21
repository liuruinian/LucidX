package com.lucidx.system.infrastructure.dataobject;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class FileObjectDO {
    private Long id;

    private String objectKey;

    private String fileName;

    private String mediaType;

    private Long byteSize;

    private String sha256;
}
