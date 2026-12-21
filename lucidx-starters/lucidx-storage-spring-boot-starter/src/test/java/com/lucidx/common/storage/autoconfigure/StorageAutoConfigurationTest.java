package com.lucidx.common.storage.autoconfigure;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import com.lucidx.common.storage.LocalObjectStore;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.common.storage.S3ObjectStore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class StorageAutoConfigurationTest {
    private final AutoConfigurations configuration = AutoConfigurations.of(StorageAutoConfiguration.class);

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner().withConfiguration(configuration);

    @Test
    void servletUsesLocalStorageByDefault(@TempDir Path root) {
        runner.withPropertyValues("lucidx.storage.root=" + root)
            .run(context -> assertThat(context).hasSingleBean(ObjectStore.class).hasSingleBean(LocalObjectStore.class));
    }

    @Test
    void nonServletApplicationsAndDisabledStorageHaveNoProvider() {
        new ApplicationContextRunner()
            .withConfiguration(configuration)
            .run(context -> assertThat(context).doesNotHaveBean(ObjectStore.class));
        runner.withPropertyValues("lucidx.storage.enabled=false")
            .run(context -> assertThat(context).doesNotHaveBean(ObjectStore.class));
    }

    @Test
    void respectsCustomProviders() {
        var custom = mock(ObjectStore.class);

        runner.withBean(ObjectStore.class, () -> custom)
            .run(context -> assertThat(context.getBean(ObjectStore.class)).isSameAs(custom));
    }

    @Test
    void refusesLocalProductionMissingCredentialsAndInsecureRemoteEndpoints() {
        runner.withPropertyValues("spring.profiles.active=prod")
            .run(context -> assertThat(context).hasFailed());
        runner.withPropertyValues("lucidx.storage.provider=s3")
            .run(context -> assertThat(context).hasFailed());
        configuredS3("http://example.invalid")
            .run(context -> assertThat(context).hasFailed());
        configuredS3("https://example.invalid/unexpected?query=1")
            .run(context -> assertThat(context).hasFailed());
        configuredS3("http://127.0.0.1:9100")
            .withPropertyValues("spring.profiles.active=cloud")
            .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void s3RequiresExplicitConfigurationAndDoesNotContactTheServerAtStartup() {
        configuredS3("https://objects.example.invalid")
            .withPropertyValues("spring.profiles.active=prod")
            .run(context -> assertThat(context).hasSingleBean(S3ObjectStore.class));
    }

    private WebApplicationContextRunner configuredS3(String endpoint) {
        return runner.withPropertyValues(
            "lucidx.storage.provider=s3",
            "lucidx.storage.endpoint=" + endpoint,
            "lucidx.storage.bucket=lucidx-test",
            "lucidx.storage.access-key=" + UUID.randomUUID(),
            "lucidx.storage.secret-key=" + UUID.randomUUID()
        );
    }
}
