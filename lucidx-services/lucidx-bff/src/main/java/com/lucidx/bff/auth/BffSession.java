package com.lucidx.bff.auth;

import lombok.Getter;
import lombok.Setter;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Getter
@Setter
public class BffSession {

    private String sessionId;
    private String userId;
    private String username;
    private String tenantId;
    private String tenantCode;
    private String isolation;
    private List<String> permissions;
    private List<String> roles;
    private long sessionVersion;
    private String accessToken;
    private String refreshToken;
    private Instant accessExpiresAt;
    private Instant refreshExpiresAt;
    private Instant createdAt;
    private Instant lastSeenAt;
    private Instant absoluteExpiresAt;
    private String csrfToken;

    public BffDtos.Profile profile() {
        return new BffDtos.Profile(
                userId,
                username,
                tenantId,
                tenantCode,
                isolation,
                List.copyOf(permissions == null ? List.of() : permissions),
                List.copyOf(roles == null ? List.of() : roles),
                sessionVersion);
    }

    // expiresIn 的计算由调用方传入 idleTimeout，避免会话对象反向依赖配置。
    public long expiresIn(Instant now, Duration idleTimeout) {
        Instant idleDeadline = lastSeenAt.plus(idleTimeout);
        Instant deadline = idleDeadline.isBefore(absoluteExpiresAt) ? idleDeadline : absoluteExpiresAt;
        return Math.max(0, Duration.between(now, deadline).toSeconds());
    }

    public boolean expired(Instant now, Duration idleTimeout) {
        return expiresIn(now, idleTimeout) <= 0;
    }

    public boolean accessExpiring(Instant now, Duration skew) {
        return accessExpiresAt == null || !accessExpiresAt.isAfter(now.plus(skew));
    }

    @Override
    public String toString() {
        return "BffSession{sessionId=" + BffTokens.sha256(sessionId)
                + ", userId=" + userId
                + ", tenantCode=" + tenantCode
                + ", accessExpiresAt=" + accessExpiresAt
                + ", refreshExpiresAt=" + refreshExpiresAt + "}";
    }
}
