package com.lucidx.common.datascope.autoconfigure;

import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.permission.FieldPolicyProvider;
import com.lucidx.common.permission.FieldPolicySnapshot;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class LxFieldPermissionAutoConfigurationTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(LxFieldPermissionAutoConfiguration.class));

    @Test
    void defaultAssemblyIsHiddenAndNotWritable() {
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(FieldGuard.class).hasSingleBean(FieldPolicyProvider.class);
            assertThat(context.getBean(FieldGuard.class).policy("user:read").access("email").privileged()).isFalse();
        });
    }

    @Test
    void noOrmOrServletIsRequired() {
        runner.withClassLoader(new FilteredClassLoader("com.baomidou", "jakarta.servlet"))
            .run(context -> assertThat(context).hasNotFailed().hasSingleBean(FieldGuard.class));
    }

    @Test
    void individualFieldSwitchDisablesOnlyFieldAdapter() {
        runner.withPropertyValues("lucidx.datascope.fields.enabled=false").run(context ->
            assertThat(context).hasNotFailed().doesNotHaveBean(FieldGuard.class).doesNotHaveBean(FieldPolicyProvider.class));
    }

    @Test
    void customProviderAndGuardOverrideDefaults() {
        FieldPolicyProvider provider = FieldPolicySnapshot::deny;
        var guard = new FieldGuard(provider);
        runner.withBean(FieldPolicyProvider.class, () -> provider).withBean(FieldGuard.class, () -> guard)
            .run(context -> {
                assertThat(context.getBean(FieldPolicyProvider.class)).isSameAs(provider);
                assertThat(context.getBean(FieldGuard.class)).isSameAs(guard);
            });
    }
}
