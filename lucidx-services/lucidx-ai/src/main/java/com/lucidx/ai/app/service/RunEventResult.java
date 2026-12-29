package com.lucidx.ai.app.service;

public record RunEventResult(String eventId, String runId, long sequence, String eventType, String data) { }
