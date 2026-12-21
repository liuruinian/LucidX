package com.lucidx.auth.config;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;

/**
 * 离线运维入口，仅在全新受限目录生成文件，不触碰运行实例或覆盖原件。
 */
public final class SigningKeyBundle {
    private SigningKeyBundle() {
    }

    public static void create(Path directory, Path previous) {
        try {
            if (Files.exists(directory)) {
                throw new IllegalArgumentException();
            }
            var existing = previous == null ? List.<JWK>of() : JwkKeySource.read(previous);
            var next = new RSAKeyGenerator(3072)
                .keyID(UUID.randomUUID().toString())
                .algorithm(JWSAlgorithm.RS256).keyUse(KeyUse.SIGNATURE).generate();
            if (directory.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Files.createDirectory(directory, PosixFilePermissions.asFileAttribute(
                    PosixFilePermissions.fromString("rwx------")));
            } else {
                // Windows 上应预先限制父目录 ACL，子目录继承该 ACL。
                Files.createDirectory(directory);
            }
            var active = new ArrayList<JWK>();
            active.add(next);
            if (previous != null) {
                var prepare = new ArrayList<>(existing);
                prepare.add(next.toPublicJWK());
                write(directory.resolve("prepare.jwks"), prepare);
                existing.stream().map(JWK::toPublicJWK).forEach(active::add);
                write(directory.resolve("retired.jwks"), List.of(next));
            }
            write(directory.resolve("active.jwks"), active);
        } catch (Exception ex) {
            throw new IllegalStateException("签名文件生成失败。检查原件、权限及新目录，勿使用不完整的输出");
        }
    }

    private static void write(Path destination, List<JWK> keys) throws Exception {
        if (destination.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.createFile(destination, PosixFilePermissions.asFileAttribute(
                PosixFilePermissions.fromString("rw-------")));
        } else {
            Files.createFile(destination);
        }
        Files.writeString(destination, new JWKSet(keys).toString(false), StandardOpenOption.WRITE);
        JwkKeySource.load(destination.toString(), null, true);
    }
}
