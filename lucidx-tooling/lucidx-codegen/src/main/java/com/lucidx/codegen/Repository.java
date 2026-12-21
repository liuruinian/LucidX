package com.lucidx.codegen;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * All checks run before the first write. Existing output is never opened in truncation mode.
 */
final class Repository {
    private static final int MAX_FILE_SIZE = 8 * 1024 * 1024;

    private final Path root;

    Repository(Path root) throws IOException {
        this.root = root.toRealPath();
        if (!Files.isRegularFile(resolve("pom.xml"), LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("仓库根目录缺少 pom.xml");
        }
    }

    Path resolve(String relative) throws IOException {
        if (!relative.matches("[a-zA-Z0-9_./-]+") || relative.startsWith("/") || relative.contains("//")) {
            throw new IllegalArgumentException("非法仓库相对路径 · " + relative);
        }
        Path path = root;
        for (String part : relative.split("/", -1)) {
            if (part.isBlank() || part.endsWith(".")) {
                throw new IllegalArgumentException("路径含有空段或穿越 · " + relative);
            }
            path = path.resolve(part);
            if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            var attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attributes.isSymbolicLink() || attributes.isOther() || !path.toRealPath().equals(path)) {
                throw new IllegalArgumentException("拒绝符号链接、联接或特殊文件 · " + relative);
            }
        }
        return path;
    }

    String content(String relative) throws IOException {
        Path path = resolve(relative);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("需要普通文件且不得超过 8 MiB · " + relative);
        }
        return Files.readString(path);
    }

    void apply(List<Artifact> artifacts, boolean write, boolean update, boolean check, PrintWriter out) throws IOException {
        Set<String> paths = new HashSet<>();
        List<Artifact> pending = new ArrayList<>();
        List<String> conflicts = new ArrayList<>();
        for (Artifact artifact : artifacts) {
            String path = artifact.path();
            if (!paths.add(path.toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("模板路径重复 · " + path);
            }
            Status status = compare(artifact);
            out.printf("%s %-10s %s%n", artifact.owner(), status, path);
            switch (status) {
                case NEW -> pending.add(artifact);
                case CHANGED -> {
                    if (update) {
                        pending.add(artifact);
                    } else if (write || check) {
                        conflicts.add(path);
                    }
                }
                case CONFLICT -> conflicts.add(path);
                case KEEP, SAME -> {
                    // B/C contents, including manual revisions, are outside generator ownership.
                }
            }
        }
        if (!conflicts.isEmpty() || check && !pending.isEmpty()) {
            throw new IllegalArgumentException("存在漂移、缺失或冲突，请审核上述路径 " + conflicts);
        }
        if (write) {
            for (Artifact artifact : pending) {
                store(artifact, update);
            }
        }
    }

    private Status compare(Artifact artifact) throws IOException {
        Path file = resolve(artifact.path());
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) {
            return Status.NEW;
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            return Status.CONFLICT;
        }
        if (artifact.owner() != Ownership.A) {
            return Status.KEEP;
        }
        String existing = content(artifact.path());
        if (artifact.content().equals(existing)) {
            return Status.SAME;
        }
        return existing.lines().limit(2).anyMatch(artifact.signature()::equals) ? Status.CHANGED : Status.CONFLICT;
    }

    private void store(Artifact artifact, boolean update) throws IOException {
        Path destination = resolve(artifact.path());
        Files.createDirectories(destination.getParent());
        Status status = compare(artifact);
        if (status == Status.NEW) {
            Files.writeString(destination, artifact.content(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            return;
        }
        if (!update || status != Status.CHANGED || artifact.owner() != Ownership.A) {
            throw new IOException("生成期间目标发生变化 · " + artifact.path());
        }

        Path temporary = Files.createTempFile(destination.getParent(), ".lucidx-", ".tmp");
        try {
            Files.writeString(temporary, artifact.content(), StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            Files.move(temporary, resolve(artifact.path()), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private enum Status {
        NEW, SAME, CHANGED, KEEP, CONFLICT
    }
}
