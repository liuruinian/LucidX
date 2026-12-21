package com.lucidx.common.storage.autoconfigure;

import java.nio.file.Path;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.jspecify.annotations.Nullable;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("lucidx.storage")
public record StorageProperties(
	@DefaultValue("local") @NotNull Provider provider,
	@DefaultValue("data/storage") @NotNull Path root,
	@Nullable String endpoint,
	@DefaultValue("us-east-1") @NotBlank String region,
	@Nullable String bucket,
	@Nullable String accessKey,
	@Nullable String secretKey
) {
	@Override
	public String toString() {
		return "StorageProperties[provider=" + this.provider + "]";
	}

	public enum Provider {
		LOCAL,
		S3
	}
}
