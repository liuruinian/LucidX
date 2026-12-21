package com.lucidx.common.storage.autoconfigure;
import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("lucidx.storage")
public record StorageProperties(
    @DefaultValue("local") Provider provider,
    @DefaultValue("data/storage") Path root,
    String endpoint,
    @DefaultValue("us-east-1") String region,
    String bucket,
    String accessKey,
    String secretKey
) {
    @Override
    public String toString() {
        return "StorageProperties[provider=" + provider + "]";
    }

    public enum Provider {
        LOCAL,
        S3
    }
}
