package com.lucidx.common.datascope;

import java.util.List;
import java.util.Map;

import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.permission.FieldDefinition;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.common.permission.SensitiveField;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FieldGuardTest {
	@AfterEach
	void clear() {
		TenantContextHolder.clear();
	}

	@Test
	void noPolicyDoesNotSilentlyPermitWrites() {
		FieldGuard guard = new FieldGuard(FieldPolicySnapshot::deny);
		assertThatThrownBy(() -> guard.requireWritable("user:update", List.of("email"))).hasMessageContaining("无权修改");
		assertThatCode(() -> guard.requireWritable("user:update", List.of())).doesNotThrowAnyException();
		assertThatThrownBy(() -> new FieldGuard(op -> null).policy("user:update")).hasMessageContaining("缺失");
		assertThatThrownBy(() -> new FieldGuard(op -> FieldPolicySnapshot.deny("other:op")).policy("user:update"))
				.hasMessageContaining("不匹配");
	}

	@Test
	void identityAndVersionMustMatchBeforeRawAccess() {
		FieldPolicySnapshot policy = new FieldPolicySnapshot(1L, 2L, 3L, "user:read",
				Map.of("user:email", new FieldAccess(FieldAccess.Read.RAW, true)));
		FieldGuard guard = new FieldGuard(op -> policy);
		TenantContextHolder.set(LxTenant.of(1L, "test", IsolationMode.ROW, 3));
		assertThat(guard.policy("user:read")).isEqualTo(policy);
		assertThatCode(() -> guard.requireWritable("user:read", List.of("user:email"))).doesNotThrowAnyException();
		TenantContextHolder.set(LxTenant.of(1L, "test", IsolationMode.ROW, 4));
		assertThatThrownBy(() -> guard.policy("user:read")).hasMessageContaining("版本不匹配");
		TenantContextHolder.set(LxTenant.platformWide(1L, "platform", 3));
		assertThatThrownBy(() -> guard.policy("user:read")).hasMessageContaining("不匹配");
	}

	@Test
	void asyncProjectionUsesPolicyAtExecutionAndDropsHiddenKeys() {
		FieldDefinition definition = new FieldDefinition("email", "user:email", SensitiveField.Mask.EMAIL,
				java.util.Set.of("user:read"));
		Map<String, Object> original = Map.of("email", "private@example.org", "id", "17");
		FieldGuard guard = new FieldGuard(FieldPolicySnapshot::deny);
		assertThat(guard.projectAtExecution(original, List.of(definition), "user:read"))
				.containsExactlyEntriesOf(Map.of("id", "17"));
		assertThat(original).containsEntry("email", "private@example.org");
		FieldPolicySnapshot masked = new FieldPolicySnapshot(1L, 2L, 3L, "user:read",
				Map.of("user:email", new FieldAccess(FieldAccess.Read.MASKED, false)));
		assertThat(guard.project(original, List.of(definition), masked)).containsEntry("email", "p***@***");
	}

	@Test
	void csvEncodingPreservesIdsAndPreventsFormulaInjection() {
		assertThat(ProtectedCsv.cell("=SUM(1,2)")).startsWith("\"'=SUM");
		assertThat(ProtectedCsv.cell(" \t+1")).startsWith("\"' ");
		assertThat(ProtectedCsv.cell("\nline")).startsWith("\"'\n");
		assertThat(ProtectedCsv.cell("a\"b")).isEqualTo("\"a\"\"b\"");
		assertThat(ProtectedCsv.cell(null)).isEqualTo("\"\"");
		assertThat(new String(ProtectedCsv.encode(List.of("id"), Map.of("id", "主键"),
				List.of(Map.of("id", "9007199254740993"))), java.nio.charset.StandardCharsets.UTF_8))
				.contains("9007199254740993");
	}
}
