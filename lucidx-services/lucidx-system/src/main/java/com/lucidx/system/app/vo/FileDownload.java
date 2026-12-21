package com.lucidx.system.app.vo;
public record FileDownload(
    FileVO metadata,
    byte[] content
) {
    @Override
    public String toString() {
        return "FileDownload[id=" + metadata.id() + "]";
    }
}
