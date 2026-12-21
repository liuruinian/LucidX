package com.lucidx.extension;

import java.util.Set;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ExtensionAccessTest {
	private static final LxTenant TENANT = LxTenant.of(5L, "first", IsolationMode.ROW, 2L);

	private static final String SAVE = "system:rule:save";

	@Test
	void onlyCurrentRowPrincipalWithMatchingOperationCanCreate() {
		DataScopePolicy valid = policy(5L, 2L, SAVE, true);
		ExtensionAccess access = new ExtensionAccess(operation -> valid);

		TenantContextHolder.runWith(TENANT, () -> {
			assertThat(access.creator(SAVE)).isSameAs(valid);
			assertThatThrownBy(() -> access.require("system:rule:list")).isInstanceOf(ServiceException.class);
		});
		rejected(LxTenant.platformWide(5L, "first", 2L), valid);
		rejected(LxTenant.actingAs(TENANT, "external"), valid);
		rejected(LxTenant.of(5L, "first", IsolationMode.SCHEMA, 2L), valid);
		rejected(TENANT, policy(4L, 2L, SAVE, true));
		rejected(TENANT, policy(5L, 3L, SAVE, true));
		rejected(TENANT, null);
		rejected(TENANT, DataScopePolicy.deny(5L, 7L, 2L, SAVE));
	}

	@Test
	void readingOneDepartmentDoesNotGrantCreationForAnotherDepartment() {
		DataScopePolicy read = policy(5L, 2L, SAVE, false);
		ExtensionAccess access = new ExtensionAccess(operation -> read);

		TenantContextHolder.runWith(TENANT, () -> {
			assertThat(access.require(SAVE)).isSameAs(read);
			assertThatThrownBy(() -> access.creator(SAVE)).isInstanceOf(ServiceException.class);
		});
	}

	private static void rejected(LxTenant tenant, DataScopePolicy policy) {
		ExtensionAccess access = new ExtensionAccess(operation -> policy);
		TenantContextHolder.runWith(tenant, () ->
			assertThatThrownBy(() -> access.require(SAVE)).isInstanceOf(ServiceException.class)
		);
	}

	private static DataScopePolicy policy(long tenant, long version, String operation, boolean self) {
		return new DataScopePolicy(tenant, 7L, version, operation, false, self, Set.of(21L), Set.of(), 22L, 25L);
	}
}
