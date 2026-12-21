package com.lucidx.common.redis.serializer;

import com.lucidx.common.redis.property.LxRedisProperties;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("租户 Key 前缀")
class TenantAwareKeySerializerTest {

	@AfterEach
	void tearDown() {
		TenantContextHolder.clear();
	}

	@Test
	@DisplayName("有租户上下文：key 落在租户段下")
	void shouldPrefixWithTenantCode() {
		TenantContextHolder.set(LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L));
		TenantAwareKeySerializer serializer = new TenantAwareKeySerializer(new LxRedisProperties());

		assertThat(serializer.prefixed("order:1")).isEqualTo("lucidx:tenant-a:order:1");
	}

	@Test
	@DisplayName("无租户上下文：落到 platform 段，不冒充任何租户")
	void shouldFallbackToPlatformSegment() {
		TenantAwareKeySerializer serializer = new TenantAwareKeySerializer(new LxRedisProperties());

		assertThat(serializer.prefixed("blacklist:token")).isEqualTo("lucidx:platform:blacklist:token");
	}

	@Test
	@DisplayName("关闭租户段后只保留一级前缀")
	void shouldAllowDisablingTenantSegment() {
		LxRedisProperties properties = new LxRedisProperties();
		properties.setTenantKeyPrefix(false);
		TenantContextHolder.set(LxTenant.of(1L, "tenant-a", IsolationMode.ROW, 0L));

		assertThat(new TenantAwareKeySerializer(properties).prefixed("order:1")).isEqualTo("lucidx:order:1");
	}

	@Test
	void nullKeysFollowTheRedisSerializerContractAndStayDistinctFromEmptyKeys() {
		TenantAwareKeySerializer serializer = new TenantAwareKeySerializer(new LxRedisProperties());

		assertThat(serializer.serialize(null)).isNull();
		assertThat(serializer.deserialize(null)).isNull();
		assertThat(serializer.serialize("")).isNotEmpty();
	}

	@Test
	@DisplayName("序列化与反序列化保持 UTF-8 中文 key 可读")
	void shouldKeepUtf8KeysReadable() {
		TenantContextHolder.set(LxTenant.of(1L, "租户甲", IsolationMode.ROW, 0L));
		TenantAwareKeySerializer serializer = new TenantAwareKeySerializer(new LxRedisProperties());

		byte[] bytes = serializer.serialize("order:1");

		assertThat(serializer.deserialize(bytes)).isEqualTo("lucidx:租户甲:order:1");
	}
}
