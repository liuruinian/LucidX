package com.lucidx.common.storage;
import java.io.IOException;
import java.io.InputStream;

import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.errors.MinioException;

/**
 * 所有请求都由 SDK 签名。桶由部署方预先创建并禁止公共访问。
 */
public final class S3ObjectStore implements ObjectStore, AutoCloseable {
    private final MinioClient client;

    private final String bucket;

    public S3ObjectStore(MinioClient client, String bucket) {
        this.client = client;
        this.bucket = bucket;
    }

    @Override
    public void put(ObjectKey key, String mediaType, long size, InputStream source) throws IOException {
        var request = PutObjectArgs.builder()
            .bucket(bucket)
            .object(key.value())
            .contentType(mediaType)
            .stream(source, size, -1L)
            .build();

        try {
            client.putObject(request);
        } catch (MinioException error) {
            throw new IOException("对象存储上传失败", error);
        }
    }

    @Override
    public InputStream open(ObjectKey key) throws IOException {
        var request = GetObjectArgs.builder()
            .bucket(bucket)
            .object(key.value())
            .build();

        try {
            return client.getObject(request);
        } catch (MinioException error) {
            throw new IOException("对象存储读取失败", error);
        }
    }

    @Override
    public void delete(ObjectKey key) throws IOException {
        var request = RemoveObjectArgs.builder()
            .bucket(bucket)
            .object(key.value())
            .build();

        try {
            client.removeObject(request);
        } catch (MinioException error) {
            throw new IOException("对象存储删除失败", error);
        }
    }

    @Override
    public void close() throws Exception {
        client.close();
    }
}
