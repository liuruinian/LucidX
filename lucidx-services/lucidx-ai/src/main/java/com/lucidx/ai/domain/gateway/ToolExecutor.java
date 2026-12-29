package com.lucidx.ai.domain.gateway;

import com.lucidx.ai.domain.run.ToolCall;
import com.lucidx.ai.domain.run.ToolResult;

public interface ToolExecutor {
	ToolResult execute(ToolCall call);
}
