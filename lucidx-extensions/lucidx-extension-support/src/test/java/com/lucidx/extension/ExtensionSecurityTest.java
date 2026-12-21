package com.lucidx.extension;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.lucidx.common.audit.aspect.AuditAspect;
import com.lucidx.common.datascope.LxDataScopeInnerInterceptor;
import com.lucidx.common.permission.DataScopePolicyProvider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ExtensionSecurityTest {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
        .withUserConfiguration(ExtensionSecurity.class)
        .withBean(DataScopePolicyProvider.class, () -> mock(DataScopePolicyProvider.class));

    @Test
    void cannotEnableAnExtensionWithoutTheAuditAspectOrDataScopeInterceptor() {
        context.withBean(AuditAspect.class, () -> mock(AuditAspect.class))
            .run(result -> assertThat(result).hasFailed());

        context.withBean(LxDataScopeInnerInterceptor.class, () -> mock(LxDataScopeInnerInterceptor.class))
            .run(result -> assertThat(result).hasFailed());
    }

    @Test
    void installsOneAccessGuardWithTheHostSecurityComponents() {
        context.withBean(AuditAspect.class, () -> mock(AuditAspect.class))
            .withBean(LxDataScopeInnerInterceptor.class, () -> mock(LxDataScopeInnerInterceptor.class))
            .run(result -> assertThat(result).hasSingleBean(ExtensionAccess.class));
    }
}
