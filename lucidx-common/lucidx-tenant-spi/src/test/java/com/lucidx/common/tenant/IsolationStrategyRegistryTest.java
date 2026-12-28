package com.lucidx.common.tenant;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class IsolationStrategyRegistryTest {

	@Test
	void emptyRegistryShouldBeImmutableAndFailClosed() {
		IsolationStrategyRegistry registry = new IsolationStrategyRegistry(List.of());

		assertThat(registry.supportedModes()).isEmpty();
		assertThatIllegalArgumentException().isThrownBy(() -> registry.require(IsolationMode.ROW));
	}

	@Test
	void registryShouldRejectNullAndDuplicateStrategies() {
		assertThatIllegalArgumentException().isThrownBy(() -> new IsolationStrategyRegistry(null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IsolationStrategyRegistry(java.util.Arrays.asList((IsolationStrategy) null)));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new IsolationStrategyRegistry(List.of(new StubStrategy(IsolationMode.ROW),
				new StubStrategy(IsolationMode.ROW))));
	}

	@Test
	void registryShouldDefensivelyCopyAndSelectByMode() {
		List<IsolationStrategy> strategies = new ArrayList<>();
		IsolationStrategy row = new StubStrategy(IsolationMode.ROW);
		IsolationStrategy schema = new StubStrategy(IsolationMode.SCHEMA);
		strategies.add(row);
		strategies.add(schema);
		IsolationStrategyRegistry registry = new IsolationStrategyRegistry(strategies);
		strategies.clear();

		assertThat(registry.supportedModes()).containsExactly(IsolationMode.ROW, IsolationMode.SCHEMA);
		assertThat(registry.require(IsolationMode.ROW)).isSameAs(row);
		assertThat(registry.require(IsolationMode.SCHEMA)).isSameAs(schema);
		assertThatIllegalArgumentException().isThrownBy(() -> registry.require(IsolationMode.DATASOURCE));
		assertThatIllegalArgumentException().isThrownBy(() -> registry.require(null));
	}

	private static final class StubStrategy implements IsolationStrategy {
		private final IsolationMode mode;

		private StubStrategy(IsolationMode mode) {
			this.mode = mode;
		}

		@Override
		public IsolationMode mode() {
			return this.mode;
		}

		@Override
		public void bind(TenantDescriptor tenant) {
		}

		@Override
		public void clear() {
		}

		@Override
		public String resolveSchema(TenantDescriptor tenant) {
			return this.mode == IsolationMode.SCHEMA ? tenant.schemaName() : null;
		}

		@Override
		public String resolveDataSourceKey(TenantDescriptor tenant) {
			return this.mode == IsolationMode.DATASOURCE ? tenant.dsKey() : null;
		}
	}
}
