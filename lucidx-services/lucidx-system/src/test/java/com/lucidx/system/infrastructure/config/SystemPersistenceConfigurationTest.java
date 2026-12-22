package com.lucidx.system.infrastructure.config;

import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.system.infrastructure.mapper.TenantMapper;
import org.junit.jupiter.api.Test;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SystemPersistenceConfigurationTest {

	@Test
	void readinessPropagatesFailureToReadTenantAccessFields() {
		TenantMapper tenants = mock(TenantMapper.class);
		DataAccessResourceFailureException failure = new DataAccessResourceFailureException("不可读取鉴权列");
		when(tenants.selectAccessByCode(LxConstants.PLATFORM_TENANT_CODE)).thenThrow(failure);

		ApplicationRunner readiness = new SystemPersistenceConfiguration().tenantAccessReadiness(tenants);
		assertThatThrownBy(() -> readiness.run(new DefaultApplicationArguments())).isSameAs(failure);
	}
}
