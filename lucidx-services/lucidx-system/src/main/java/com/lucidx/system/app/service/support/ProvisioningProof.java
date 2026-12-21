package com.lucidx.system.app.service.support;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.lucidx.system.app.dto.ProvisionTenantCmd;

/**
 * 固定顺序和长度前缀区分每个字段。只持久化经过带盐口令编码器处理的校验值。
 */
@Component
public final class ProvisioningProof {
    private final PasswordEncoder encoder;

    public ProvisioningProof(PasswordEncoder encoder) {
        this.encoder = encoder;
    }

    public String encode(ProvisionTenantCmd command) {
        return encoder.encode(fingerprint(command));
    }

    public boolean matches(ProvisionTenantCmd command, String proof) {
        return encoder.matches(fingerprint(command), proof);
    }

    private String fingerprint(ProvisionTenantCmd command) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("缺少 SHA-256", failure);
        }

        for (String value : List.of(command.tenantCode(), command.tenantName(), command.packageId().toString(),
            command.organizationName(), command.username(), command.password())) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
            digest.update(bytes);
            Arrays.fill(bytes, (byte) 0);
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
