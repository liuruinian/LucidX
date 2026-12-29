package com.lucidx.ai.app.service.impl;

import java.util.List;

import com.lucidx.ai.app.service.ToolLoopService;
import com.lucidx.ai.domain.gateway.ToolExecutor;
import com.lucidx.ai.domain.run.ToolCall;
import com.lucidx.ai.domain.run.ToolResult;
import org.springframework.stereotype.Service;

@Service
public class ToolLoopServiceImpl implements ToolLoopService {
	@Override
	public List<ToolResult> execute(List<ToolCall> calls, ToolExecutor executor, int maxCalls) {
		if (calls == null || executor == null || maxCalls < 1 || maxCalls > 100 || calls.size() > maxCalls) {
			throw new IllegalArgumentException("工具循环预算不合法");
		}
		return calls.stream().map(call -> {
			try {
				return executor.execute(call);
			}
			catch (RuntimeException failure) {
				return new ToolResult(call.callId(), call.name(), false, "工具调用失败");
			}
		}).toList();
	}
}
