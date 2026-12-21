package com.lucidx.bff.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;

@Getter
@Setter
public class BffSession {

	private String sessionId;
	private String userId;
	private String username;
	private String tenantId;
	private String tenantCode;
	private String isolation;
	private List<String> permissions = List.of();
	private List<String> roles = List.of();
	private long sessionVersion;
	private String accessToken;
	private String refreshToken;
	private Instant accessExpiresAt;
	private Instant refreshExpiresAt;
	private Instant createdAt;
	private Instant lastSeenAt;
	private Instant absoluteExpiresAt;
	private String csrfToken;

	private transient boolean renewed;

	public void setPermissions(@Nullable List<String> permissions) {
		this.permissions = permissions == null ? List.of() : List.copyOf(permissions);
	}

	public void setRoles(@Nullable List<String> roles) {
		this.roles = roles == null ? List.of() : List.copyOf(roles);
	}

	public BffDtos.Profile profile() {
		return new BffDtos.Profile(this.userId, this.username, this.tenantId, this.tenantCode,
			this.isolation, this.permissions, this.roles, this.sessionVersion);
	}

	// expiresIn 的计算由调用方传入 idleTimeout，避免会话对象反向依赖配置。
	public long expiresIn(Instant now, Duration idleTimeout) {
		Instant idleDeadline = this.lastSeenAt.plus(idleTimeout);
		Instant deadline = idleDeadline.isBefore(this.absoluteExpiresAt) ?
			idleDeadline : this.absoluteExpiresAt;
		return Math.max(0, Duration.between(now, deadline).toSeconds());
	}

	public boolean expired(Instant now, Duration idleTimeout) {
		return expiresIn(now, idleTimeout) <= 0;
	}

	public boolean accessExpiring(Instant now, Duration skew) {
		return this.accessExpiresAt == null || !this.accessExpiresAt.isAfter(now.plus(skew));
	}

	@Override
	public String toString() {
		return "BffSession[redacted]";
	}
}
