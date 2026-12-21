package com.lucidx.common.storage.autoconfigure;
import java.io.IOException;
import java.net.URI;

import io.minio.MinioClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.lucidx.common.core.config.ProductionSettings;
import com.lucidx.common.storage.LocalObjectStore;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.common.storage.S3ObjectStore;

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "lucidx.storage", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(StorageProperties.class)
public class StorageAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean(ObjectStore.class)
    @ConditionalOnProperty(prefix = "lucidx.storage", name = "provider", havingValue = "local", matchIfMissing = true)
    LocalObjectStore localObjectStore(StorageProperties properties, Environment environment) throws IOException {
        if (production(environment)) {
            throw new IllegalStateException("生产文件存储必须选择 S3");
        }
        return new LocalObjectStore(properties.root());
    }

    private static boolean production(Environment environment) {
        return ProductionSettings.production(environment.getActiveProfiles(), environment.getDefaultProfiles());
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(MinioClient.class)
    @ConditionalOnProperty(prefix = "lucidx.storage", name = "provider", havingValue = "s3")
    static class S3Configuration {
        @Bean
        @ConditionalOnMissingBean(ObjectStore.class)
        S3ObjectStore s3ObjectStore(StorageProperties properties, Environment environment) {
            checkEndpoint(properties.endpoint(), production(environment));
            if (properties.accessKey() == null || properties.accessKey().isBlank()
                || properties.bucket() == null || !properties.bucket().matches("[a-z0-9][a-z0-9.-]{1,61}[a-z0-9]")
                || properties.region() == null || properties.region().isBlank()) {
                throw new IllegalStateException("需要显式配置 S3 凭据、存储桶和区域");
            }
            ProductionSettings.secret("STORAGE_SECRET_KEY", properties.secretKey());

            var client = MinioClient.builder()
                .endpoint(properties.endpoint())
                .credentials(properties.accessKey(), properties.secretKey())
                .region(properties.region())
                .build();
            client.setTimeout(3_000, 15_000, 15_000);
            return new S3ObjectStore(client, properties.bucket());
        }

        private void checkEndpoint(String endpoint, boolean production) {
            if (!production && endpoint != null && endpoint.matches("http://127\\.0\\.0\\.1:[1-9][0-9]{0,4}")
                && URI.create(endpoint).getPort() <= 65535) {
                return;
            }
            var uri = ProductionSettings.https("STORAGE_ENDPOINT", endpoint);
            if (!uri.getPath().isEmpty() && !"/".equals(uri.getPath()) || uri.getRawQuery() != null) {
                throw new IllegalStateException("S3 地址不能包含路径或查询参数");
            }
        }
    }
}
