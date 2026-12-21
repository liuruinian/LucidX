package com.lucidx.common.storage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalObjectStoreTest {
    @TempDir
    Path temporary;

    @Test
    void writesExactlyOnceChecksSizeAndDeletesIdempotently() throws IOException {
        var store = new LocalObjectStore(temporary.resolve("bucket"));
        var key = ObjectKey.generate(1);
        byte[] content = {1, 2, 3};

        store.put(key, "text/plain", content.length, new ByteArrayInputStream(content));

        assertThatThrownBy(() -> store.put(key, "text/plain", 1, new ByteArrayInputStream(new byte[1])))
            .isInstanceOf(FileAlreadyExistsException.class);
        try (var input = store.open(key)) {
            assertThat(input.readAllBytes()).isEqualTo(content);
        }
        store.delete(key);
        store.delete(key);
        assertThatThrownBy(() -> store.open(key)).isInstanceOf(IOException.class);
    }

    @Test
    void removesIncompleteObjectsAndPreservesTheOriginalFailure() throws IOException {
        var store = new LocalObjectStore(temporary);
        var key = ObjectKey.generate(2);
        var failure = new IOException("source unavailable");
        var broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw failure;
            }
        };

        assertThatThrownBy(() -> store.put(key, "text/plain", 1, broken)).isSameAs(failure);
        assertThatThrownBy(() -> store.put(key, "text/plain", 2, new ByteArrayInputStream(new byte[1])))
            .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> store.put(key, "text/plain", 1, new ByteArrayInputStream(new byte[2])))
            .isInstanceOf(IOException.class);
        assertThat(temporary).isEmptyDirectory();
    }

    @Test
    void refusesDirectoryLinksBothBeforeAndAfterStartup() throws Exception {
        var root = temporary.resolve("objects");
        var store = new LocalObjectStore(root);
        Files.delete(root);
        Path other = Files.createDirectory(temporary.resolve("outside"));
        if (System.getProperty("os.name").startsWith("Windows")) {
            var junction = new ProcessBuilder("cmd.exe", "/d", "/c", "mklink", "/J", root.toString(), other.toString()).start();
            assertThat(junction.waitFor()).isZero();
        } else {
            Files.createSymbolicLink(root, other);
        }

        try {
            assertThatThrownBy(() -> new LocalObjectStore(root.resolve("bucket"))).isInstanceOf(IOException.class);
            assertThatThrownBy(() -> store.put(ObjectKey.generate(6), "text/plain", 1, new ByteArrayInputStream(new byte[1])))
                .isInstanceOf(IOException.class);
            assertThat(other).isEmptyDirectory();
        } finally {
            Files.delete(root);
        }
    }

    @Test
    void refusesConfiguredRootThatIsAFile() throws IOException {
        Path file = Files.createFile(temporary.resolve("invalid"));

        assertThatThrownBy(() -> new LocalObjectStore(file)).isInstanceOf(IOException.class);
    }
}
