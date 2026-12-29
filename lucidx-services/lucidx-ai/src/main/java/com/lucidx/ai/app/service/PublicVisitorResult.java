package com.lucidx.ai.app.service;

import java.util.UUID;

public record PublicVisitorResult(UUID visitorId, String token, long expiresAtEpochSeconds) { }
