package com.lucidx.ai.domain.run;

public record ToolResult(String callId, String name, boolean success, String output) { }
