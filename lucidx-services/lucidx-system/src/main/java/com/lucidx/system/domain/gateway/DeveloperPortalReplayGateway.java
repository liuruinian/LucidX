package com.lucidx.system.domain.gateway;

import java.time.Instant;

/** 跨服务实例共享的 API-Key 签名重放端口。 */
public interface DeveloperPortalReplayGateway {

	boolean claim(String replayKey, Instant expiresAt);

	int purgeExpired();
}
