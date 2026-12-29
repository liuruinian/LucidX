package com.lucidx.ai.app.service;

import java.util.List;

import com.lucidx.ai.domain.gateway.ToolExecutor;
import com.lucidx.ai.domain.run.ToolCall;
import com.lucidx.ai.domain.run.ToolResult;

public interface ToolLoopService {
	List<ToolResult> execute(List<ToolCall> calls, ToolExecutor executor, int maxCalls);
}
