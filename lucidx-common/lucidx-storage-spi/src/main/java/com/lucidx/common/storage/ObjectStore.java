package com.lucidx.common.storage;
import java.io.IOException;
import java.io.InputStream;

/**
 * 调用方负责鉴权以及关闭传入和返回的流。对象私有，不向浏览器返回底层地址或存储凭据。
 */
public interface ObjectStore {
    void put(ObjectKey key, String mediaType, long size, InputStream source) throws IOException;

    InputStream open(ObjectKey key) throws IOException;

    /**
     * 对象已不存在也视为完成，便于数据库清理任务在中断后重放。
     */
    void delete(ObjectKey key) throws IOException;
}
