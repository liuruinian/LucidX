package com.lucidx.common.metering;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class MeteringContractTest {

	private static final Instant NOW = Instant.parse("2026-12-28T00:00:00Z");

	@Test
	void usageEventShouldPreserveScaleAndRedactSubject() {
		BigDecimal quantity = new BigDecimal("12.3400");
		UsageEvent event = new UsageEvent(UUID.randomUUID().toString(), 7L, NOW, "API_CALLS", quantity,
			"count", "GATEWAY", "user-8");

		assertThat(event.quantity()).isEqualByComparingTo(quantity);
		assertThat(event.quantity().scale()).isEqualTo(4);
		assertThat(event.toString()).contains("API_CALLS").doesNotContain("user-8");
		assertThatIllegalArgumentException().isThrownBy(
			() -> new UsageEvent("bad", 7L, NOW, "API_CALLS", BigDecimal.ONE, "count", "GATEWAY", null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new UsageEvent(UUID.randomUUID().toString(), 0L, NOW, "API_CALLS", BigDecimal.ONE,
				"count", "GATEWAY", null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new UsageEvent(UUID.randomUUID().toString(), 7L, null, "API_CALLS", BigDecimal.ONE,
				"count", "GATEWAY", null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new UsageEvent(UUID.randomUUID().toString(), 7L, NOW, "bad metric", BigDecimal.ONE,
				"count", "GATEWAY", null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new UsageEvent(UUID.randomUUID().toString(), 7L, NOW, "API_CALLS", BigDecimal.ZERO,
				"count", "GATEWAY", null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new UsageEvent(UUID.randomUUID().toString(), 7L, NOW, "API_CALLS", BigDecimal.ONE,
				"bad unit", "GATEWAY", null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new UsageEvent(UUID.randomUUID().toString(), 7L, NOW, "API_CALLS", BigDecimal.ONE,
				"count", "bad source", null));
	}

	@Test
	void quotaShouldRequirePositiveLimitsAndStableDenialReasons() {
		QuotaDefinition definition = new QuotaDefinition(7L, "API_CALLS", new BigDecimal("100.00"),
			QuotaWindow.DAY);
		QuotaDecision allowed = new QuotaDecision(7L, "API_CALLS", new BigDecimal("99.99"),
			new BigDecimal("100.00"), QuotaWindow.DAY, true, null);
		QuotaDecision denied = new QuotaDecision(7L, "API_CALLS", new BigDecimal("100.01"),
			new BigDecimal("100.00"), QuotaWindow.DAY, false, "QUOTA_EXCEEDED");

		assertThat(definition.limit()).isEqualByComparingTo("100.00");
		assertThat(allowed.allowed()).isTrue();
		assertThat(denied.reasonCode()).isEqualTo("QUOTA_EXCEEDED");
		assertThatIllegalArgumentException().isThrownBy(
			() -> new QuotaDefinition(7L, "API_CALLS", BigDecimal.ZERO, QuotaWindow.DAY));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new QuotaDefinition(7L, "API_CALLS", BigDecimal.ONE, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new QuotaDecision(7L, "API_CALLS", BigDecimal.ONE, BigDecimal.ONE, QuotaWindow.DAY,
				false, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new QuotaDecision(7L, "API_CALLS", BigDecimal.ONE, BigDecimal.ONE, QuotaWindow.DAY,
				true, "QUOTA_EXCEEDED"));
	}

	@Test
	void billingSummaryShouldBeImmutableAndRejectMixedCurrencies() {
		BillingLine first = new BillingLine("API_CALLS", new BigDecimal("10.00"), new BigDecimal("1.25"),
			"USD");
		BillingLine second = new BillingLine("STORAGE", new BigDecimal("2.00"), new BigDecimal("0.50"),
			"USD");
		List<BillingLine> lines = new ArrayList<>(List.of(first, second));
		BillingSummary summary = new BillingSummary(7L, YearMonth.of(2026, 12), lines,
			new BigDecimal("1.75"), "USD");
		lines.clear();

		assertThat(summary.lines()).containsExactly(first, second);
		assertThat(summary.total()).isEqualByComparingTo("1.75");
		assertThatExceptionOfType(UnsupportedOperationException.class).isThrownBy(() -> summary.lines().clear());
		assertThatIllegalArgumentException().isThrownBy(
			() -> new BillingSummary(7L, YearMonth.of(2026, 12), List.of(first,
				new BillingLine("STORAGE", BigDecimal.ONE, BigDecimal.ONE, "EUR")),
				new BigDecimal("2.25"), "USD"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new BillingSummary(7L, YearMonth.of(2026, 12), List.of(first),
				new BigDecimal("2.00"), "USD"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new BillingLine("API_CALLS", BigDecimal.ONE, BigDecimal.ONE, "usd"));
	}

	@Test
	void portsShouldExposeOnlyFrameworkFreeReadOrRecordTypes() {
		for (Class<?> port : List.of(UsageRecorder.class, QuotaCenter.class, BillingSummaryReader.class)) {
			for (Method method : port.getDeclaredMethods()) {
				assertFrameworkFree(method.getReturnType());
				for (Class<?> parameter : method.getParameterTypes()) {
					assertFrameworkFree(parameter);
				}
			}
		}
	}

	private static void assertFrameworkFree(Class<?> type) {
		String packageName = type.getPackageName();
		assertThat(packageName.startsWith("java.") || packageName.startsWith("com.lucidx.common.metering"))
			.as("port type must be framework-free: %s", type.getName()).isTrue();
	}
}
