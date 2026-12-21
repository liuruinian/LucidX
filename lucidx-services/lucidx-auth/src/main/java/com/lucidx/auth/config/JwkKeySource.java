package com.lucidx.auth.config;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Signature;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSelector;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyOperation;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.JSONObjectUtils;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** The authorization server's JWK endpoint and decoder can only see public keys. */
public final class JwkKeySource implements JWKSource<SecurityContext> {
    private static final int MAX_FILE_SIZE = 256 * 1024;
    private final JWKSet published;
    private final JwtEncoder encoder;

    private JwkKeySource(List<JWK> keys, String requested) throws Exception {
        RSAKey active = null;
        var publicKeys = new ArrayList<JWK>();
        var ids = new HashSet<String>();
        for (JWK key : keys) {
            if (!(key instanceof RSAKey rsa) || rsa.size() < 2048 || rsa.getKeyID() == null
                || !rsa.getKeyID().matches("[A-Za-z0-9._-]{1,128}") || !ids.add(rsa.getKeyID())
                || (rsa.getKeyUse() != null && !KeyUse.SIGNATURE.equals(rsa.getKeyUse()))
                || (rsa.getAlgorithm() != null && !JWSAlgorithm.RS256.equals(rsa.getAlgorithm()))
                || (rsa.getKeyOperations() != null && !rsa.getKeyOperations().contains(
                    rsa.isPrivate() ? KeyOperation.SIGN : KeyOperation.VERIFY))) {
                throw new IllegalStateException("JWK 必须为独立 kid 的 RS256 签名密钥");
            }
            publicKeys.add(new RSAKey.Builder(rsa.toRSAPublicKey())
                .keyID(rsa.getKeyID())
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256)
                .build());
            if (rsa.isPrivate()) {
                if (active != null) {
                    throw new IllegalStateException("轮换窗口只保留旧公钥");
                }
                active = rsa;
            }
        }
        if (active == null || (requested != null && !requested.isBlank() && !requested.equals(active.getKeyID()))) {
            throw new IllegalStateException("JWK 签名密钥与 active-kid 不匹配");
        }
        // Reject inconsistent public/private material at startup, before issuing tokens.
        byte[] probe = UUID.randomUUID().toString().getBytes(StandardCharsets.US_ASCII);
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(active.toRSAPrivateKey());
        signature.update(probe);
        byte[] signed = signature.sign();
        signature.initVerify(active.toRSAPublicKey());
        signature.update(probe);
        if (!signature.verify(signed)) {
            throw new IllegalStateException("JWK 公私钥不匹配");
        }

        published = new JWKSet(publicKeys);
        encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(active)));
    }

    public static JwkKeySource load(String file, String kid, boolean production) {
        try {
            if (file == null || file.isBlank()) {
                if (production || (kid != null && !kid.isBlank())) {
                    throw new IllegalStateException("缺少 AUTH_JWK_FILE");
                }
                return new JwkKeySource(List.of(new RSAKeyGenerator(2048)
                    .keyID("dev-" + UUID.randomUUID()).generate()), null);
            }
            return new JwkKeySource(read(Path.of(file)), kid);
        } catch (Exception failure) {
            // Never include a filesystem path or parser/crypto exception that can expose key data.
            throw new IllegalStateException("JWK 无效。检查 AUTH_JWK_FILE、AUTH_ACTIVE_KID 和唯一 RS256 签名私钥");
        }
    }

    static List<JWK> read(Path path) throws Exception {
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException("JWK 文件不存在");
        }
        byte[] bytes;
        try (InputStream stream = Files.newInputStream(path)) {
            bytes = stream.readNBytes(MAX_FILE_SIZE + 1);
        }
        if (bytes.length > MAX_FILE_SIZE) {
            throw new IllegalStateException("JWK 文件过大");
        }
        var json = JSONObjectUtils.parse(new String(bytes, StandardCharsets.UTF_8));
        if (!json.containsKey("keys")) {
            return List.of(JWK.parse(json));
        }
        var keys = JWKSet.parse(json).getKeys();
        if (!(json.get("keys") instanceof List<?> raw) || raw.size() != keys.size()) {
            throw new IllegalStateException("JWK Set 包含不支持的密钥");
        }
        return keys;
    }

    @Override
    public List<JWK> get(JWKSelector selector, SecurityContext context) {
        return selector.select(published);
    }

    JwtEncoder encoder() {
        return encoder;
    }
}
