package com.lucidx.common.tenant;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** 按隔离模式选择策略；未实现模式与重复策略均失败关闭。 */
public final class IsolationStrategyRegistry {

	private final List<IsolationStrategy> strategies;

	private final Map<IsolationMode, IsolationStrategy> byMode;

	public IsolationStrategyRegistry(List<IsolationStrategy> strategies) {
		if (strategies == null) {
			throw new IllegalArgumentException("strategies 不能为空");
		}
		for (IsolationStrategy strategy : strategies) {
			if (strategy == null) {
				throw new IllegalArgumentException("strategy 不能为空");
			}
		}
		this.strategies = List.copyOf(strategies);
		Map<IsolationMode, IsolationStrategy> selected = new EnumMap<>(IsolationMode.class);
		for (IsolationStrategy strategy : this.strategies) {
			IsolationMode mode = strategy.mode();
			if (mode == null) {
				throw new IllegalArgumentException("strategy.mode 不能为空");
			}
			if (selected.putIfAbsent(mode, strategy) != null) {
				throw new IllegalArgumentException("重复的隔离策略: " + mode);
			}
		}
		this.byMode = Map.copyOf(selected);
	}

	public List<IsolationStrategy> strategies() {
		return this.strategies;
	}

	public List<IsolationMode> supportedModes() {
		return Arrays.stream(IsolationMode.values()).filter(this.byMode::containsKey).toList();
	}

	public IsolationStrategy require(IsolationMode mode) {
		if (mode == null) {
			throw new IllegalArgumentException("mode 不能为空");
		}
		IsolationStrategy strategy = this.byMode.get(mode);
		if (strategy == null) {
			throw new IllegalArgumentException("隔离策略未实现: " + mode);
		}
		return strategy;
	}
}
