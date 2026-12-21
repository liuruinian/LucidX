package com.lucidx.codegen;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RepositoryTest {
    @TempDir
    Path sandbox;

    @Test
    void rejectsTraversalAbsoluteDriveAndBackslashPathsAndMissingRepository() throws Exception {
        assertThatThrownBy(() -> new Repository(sandbox)).hasMessageContaining("pom.xml");
        Files.createFile(sandbox.resolve("pom.xml"));
        Repository repository = new Repository(sandbox);

        for (String path : List.of("../escape", "a/../../file", "/outside", "d:/dev", "a\\..\\out", "file:stream", "./file")) {
            assertThatThrownBy(() -> repository.resolve(path))
                .as(path)
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void rejectsLinkedParentAndLinkedTargetWithoutWritingOutside() throws Exception {
        Path root = Files.createDirectory(sandbox.resolve("root"));
        Files.createFile(root.resolve("pom.xml"));
        Repository repository = new Repository(root);
        Path outside = Files.createDirectory(sandbox.resolve("outside"));
        Path outsideFile = Files.writeString(outside.resolve("file"), "original");
        if (System.getProperty("os.name").startsWith("Windows")) {
            var junction = new ProcessBuilder("cmd.exe", "/d", "/c", "mklink", "/J",
                root.resolve("linked").toString(), outside.toString()).start();
            assertThat(junction.waitFor()).isZero();
        } else {
            Files.createSymbolicLink(root.resolve("linked"), outside);
            Files.createSymbolicLink(root.resolve("link.txt"), outsideFile);
            assertThatThrownBy(() -> repository.resolve("link.txt")).hasMessageContaining("链接");
        }

        assertThatThrownBy(() -> repository.resolve("linked/file")).hasMessageContaining("链接");
        assertThat(outsideFile).hasContent("original");
        Files.delete(root.resolve("linked"));
    }

    @Test
    void preflightsAllPathsBeforeWritingAndKeepsHardLinkTargetIntact() throws Exception {
        Files.createFile(sandbox.resolve("pom.xml"));
        var repository = new Repository(sandbox);
        var output = new PrintWriter(new StringWriter());
        var first = new Artifact(Ownership.A, "first.txt", "// lucidx-codegen:v1 system:asset\nnew");
        var last = new Artifact(Ownership.A, "last.txt", "// lucidx-codegen:v1 system:asset\nnew");
        Path other = Files.writeString(sandbox.resolve("other.txt"), "// lucidx-codegen:v1 system:asset\nold");
        Files.createLink(sandbox.resolve("last.txt"), other);

        assertThatThrownBy(() -> repository.apply(List.of(first, last), true, false, false, output))
            .hasMessageContaining("last.txt");
        assertThat(sandbox.resolve("first.txt")).doesNotExist();

        repository.apply(List.of(first, last), true, true, false, output);
        assertThat(other).content().endsWith("old");
        assertThat(sandbox.resolve("last.txt")).content().endsWith("new");
    }
}
