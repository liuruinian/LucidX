package com.lucidx.ai.domain.run;

import java.util.Map;

public record ToolCall(String callId, String name, Map<String, Object> arguments) { }
