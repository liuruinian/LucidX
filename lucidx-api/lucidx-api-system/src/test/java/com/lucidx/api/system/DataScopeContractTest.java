package com.lucidx.api.system;

import java.util.Set;

import com.lucidx.api.system.fallback.RemoteDataScopeServiceFallbackFactory;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.permission.DataScopePolicy;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.exc.MismatchedInputException;

import org.springframework.cloud.openfeign.FeignClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataScopeContractTest {
	@Test
	void contractCarriesExactIdentityOperationAndVersion() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		String json = """
			{\"tenantId\":\"9007199254740993\",\"userId\":\"9007199254740995\",\"sessionVersion\":\"12\",\
			\"permission\":\"order:read\",\"all\":false,\"self\":true,\
			\"departmentIds\":[\"9007199254740997\"],\"organizationIds\":[],\"primaryDepartmentId\":null,\
			\"primaryOrganizationId\":null}\
			""";
		DataScopePolicy snapshot = mapper.readValue(json, DataScopePolicy.class);
		assertThat(snapshot.tenantId()).isEqualTo(9007199254740993L);
		assertThat(snapshot.departmentIds()).containsExactly(9007199254740997L);
		assertThat(mapper.readValue(mapper.writeValueAsString(snapshot), DataScopePolicy.class)).isEqualTo(snapshot);
		assertThat(RemoteDataScopeService.class.getAnnotation(FeignClient.class).path())
				.startsWith(SystemApiConstants.INTERNAL_PREFIX);
	}

	@Test
	void unavailableProviderIsAnErrorNotPermissiveSnapshot() {
		R<DataScopePolicy> result = new RemoteDataScopeServiceFallbackFactory()
				.create(new IllegalStateException("测试异常"))
			.loadSnapshot(1L, 2L, 3L, "order:read");
		assertThat(result.code()).isEqualTo(ErrorCode.REMOTE_CALL_FAILED.getCode());
		assertThat(result.data()).isNull();
		assertThat(new SystemApiFallbacks().remoteDataScopeServiceFallbackFactory()).isNotNull();
	}

	@Test
	void invalidSnapshotCannotBeDeserializedAsAll() {
		assertThatThrownBy(() -> new ObjectMapper().readValue("{\"all\":true}", DataScopePolicy.class))
			.isInstanceOf(MismatchedInputException.class);
		assertThatThrownBy(() -> new ObjectMapper().readValue(
			"{\"all\":true,\"self\":false}", DataScopePolicy.class))
			.hasRootCauseInstanceOf(IllegalArgumentException.class);
		assertThat(DataScopePolicy.deny(1L, 2L, 3L, "order:read").departmentIds()).isEqualTo(Set.of());
	}
}
