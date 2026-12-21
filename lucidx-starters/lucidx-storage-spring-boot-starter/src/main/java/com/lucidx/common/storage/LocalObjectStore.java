package com.lucidx.common.storage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;

/**
 * 仅用于开发。存储目录必须由服务账户独占，并位于 Web 根目录之外。
 */
public final class LocalObjectStore implements ObjectStore {
    private final Path root;

    public LocalObjectStore(Path directory) throws IOException {
        root = directory.toAbsolutePath().normalize();
        if (root.getParent() == null) {
            throw new IOException("存储目录不能为文件系统根目录");
        }

        Path current = root.getRoot();
        for (Path part : root) {
            current = current.resolve(part);
            if (Files.notExists(current, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Files.createDirectory(current);
                } catch (FileAlreadyExistsException race) {
                    // 并发创建后仍要检查目录是否安全。
                    verifyDirectory(current);
                }
            }
            verifyDirectory(current);
        }
    }

    @Override
    public void put(ObjectKey key, String mediaType, long size, InputStream source) throws IOException {
        Path path = file(key);
        var stream = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        try (stream) {
            byte[] buffer = new byte[8192];
            long remaining = size;
            while (remaining > 0) {
                int count = source.read(buffer, 0, (int) Math.min(remaining, buffer.length));
                if (count < 0) {
                    throw new IOException("上传内容短于声明大小");
                }
                stream.write(buffer, 0, count);
                remaining -= count;
            }
            if (size <= 0 || source.read() != -1) {
                throw new IOException("上传内容与声明大小不符");
            }
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    @Override
    public InputStream open(ObjectKey key) throws IOException {
        Path path = file(key);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("存储对象不存在或不可读");
        }
        return Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS);
    }

    @Override
    public void delete(ObjectKey key) throws IOException {
        Files.deleteIfExists(file(key));
    }

    private Path file(ObjectKey key) throws IOException {
        verifyDirectory(root);
        return root.resolve(key.value().replace('/', '_'));
    }

    private static void verifyDirectory(Path directory) throws IOException {
        var attributes = Files.readAttributes(directory, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isDirectory() || attributes.isSymbolicLink() || attributes.isOther()
            || !directory.toRealPath().equals(directory)) {
            throw new IOException("存储目录不存在、不可用或包含文件系统链接");
        }
    }
}
