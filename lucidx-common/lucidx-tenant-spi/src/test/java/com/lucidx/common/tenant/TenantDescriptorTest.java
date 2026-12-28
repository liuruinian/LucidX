package com.lucidx.common.tenant;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class TenantDescriptorTest {

	@Test
	void rowDescriptorShouldRejectPhysicalLocationData() {
		TenantDescriptor descriptor = TenantDescriptor.row(7L, "tenant-a");

		assertThat(descriptor.isolation()).isEqualTo(IsolationMode.ROW);
		assertThat(descriptor.hasSchema()).isFalse();
		assertThat(descriptor.hasDataSource()).isFalse();
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, "tenant-a", IsolationMode.ROW, "lx_tenant_a", null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, "tenant-a", IsolationMode.ROW, null, "ds-a"));
	}

	@Test
	void schemaDescriptorShouldRequireValidSchemaAndNoDataSource() {
		TenantDescriptor descriptor = new TenantDescriptor(7L, "tenant-a", IsolationMode.SCHEMA,
			"lx_tenant_a", null);

		assertThat(descriptor.hasSchema()).isTrue();
		assertThat(descriptor.hasDataSource()).isFalse();
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, "tenant-a", IsolationMode.SCHEMA, null, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, "tenant-a", IsolationMode.SCHEMA, "LX_TENANT_A", null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, "tenant-a", IsolationMode.SCHEMA, "lx_tenant_a", "ds-a"));
	}

	@Test
	void dataSourceDescriptorShouldRequireValidKeyAndNoSchema() {
		TenantDescriptor descriptor = new TenantDescriptor(7L, "tenant-a", IsolationMode.DATASOURCE,
			null, "tenant-a-db");

		assertThat(descriptor.hasDataSource()).isTrue();
		assertThat(descriptor.hasSchema()).isFalse();
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, "tenant-a", IsolationMode.DATASOURCE, null, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, "tenant-a", IsolationMode.DATASOURCE, null, "bad key"));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, "tenant-a", IsolationMode.DATASOURCE, "lx_tenant_a", "tenant-a-db"));
	}

	@Test
	void identityAndModeShouldBeExplicitAndBounded() {
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(null, "tenant-a", IsolationMode.ROW, null, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(0L, "tenant-a", IsolationMode.ROW, null, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, " ", IsolationMode.ROW, null, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, "tenant-a", null, null, null));
		assertThatIllegalArgumentException().isThrownBy(
			() -> new TenantDescriptor(7L, "bad\ncode", IsolationMode.ROW, null, null));
	}
}
