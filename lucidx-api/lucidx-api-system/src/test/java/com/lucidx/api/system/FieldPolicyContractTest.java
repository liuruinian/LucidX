package com.lucidx.api.system;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lucidx.api.system.fallback.RemoteFieldPolicyServiceFallbackFactory;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.permission.FieldPolicySnapshot;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FieldPolicyContractTest {
	@Test
	void exactLongIdentityAndImmutableFieldPolicyRoundTrip() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		String json = """
			{\"tenantId\":\"9007199254740993\",\"userId\":\"9007199254740995\",\"sessionVersion\":\"12\",\
			\"operation\":\"user:read\",\"fields\":{\"user:email\":{\"read\":\"MASKED\",\
			\"writable\":false}}}\
			""";
		FieldPolicySnapshot policy = mapper.readValue(json, FieldPolicySnapshot.class);
		assertThat(policy.tenantId()).isEqualTo(9007199254740993L);
		assertThat(policy.userId()).isEqualTo(9007199254740995L);
		assertThat(mapper.readValue(mapper.writeValueAsString(policy), FieldPolicySnapshot.class)).isEqualTo(policy);
		assertThatThrownBy(() -> policy.fields().clear()).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	void fallbackIsAnErrorAndMalformedRawPolicyCannotBeAccepted() {
		R<FieldPolicySnapshot> failed = new RemoteFieldPolicyServiceFallbackFactory()
				.create(new IllegalStateException("测试错误"))
			.loadSnapshot(1L, 2L, 3L, "user:read");
		assertThat(failed.code()).isEqualTo(ErrorCode.REMOTE_CALL_FAILED.getCode());
		assertThat(failed.data()).isNull();
		assertThat(new SystemApiFallbacks().remoteFieldPolicyServiceFallbackFactory()).isNotNull();
		assertThatThrownBy(() -> new ObjectMapper()
				.readValue("{\"operation\":\"user:read\",\"fields\":{\"email\":{\"read\":\"RAW\",\"writable\":true}}}",
				FieldPolicySnapshot.class))
			.hasRootCauseInstanceOf(IllegalArgumentException.class);
	}
}
