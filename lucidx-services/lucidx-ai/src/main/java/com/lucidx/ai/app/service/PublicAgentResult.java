package com.lucidx.ai.app.service;

import java.util.UUID;

/** Deliberately small projection for unauthenticated public pages. */
public record PublicAgentResult(UUID uuid, String name, boolean enabled) { }
