package com.lucidx.ai.domain.run;

public record RunEvent(String eventId, String runId, long sequence, String eventType, String data) { }
