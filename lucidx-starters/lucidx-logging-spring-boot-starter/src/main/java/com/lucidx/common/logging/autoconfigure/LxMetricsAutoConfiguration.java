package com.lucidx.common.logging.autoconfigure;

import java.io.IOException;

import com.lucidx.common.logging.metrics.MetricsEndpoint;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@ConditionalOnClass(PrometheusMeterRegistry.class)
@ConditionalOnWebApplication
@ConditionalOnProperty(prefix = "lucidx.metrics", name = "enabled", havingValue = "true")
public class LxMetricsAutoConfiguration {
	@Bean(initMethod = "start", destroyMethod = "close")
	@ConditionalOnMissingBean
	public MetricsEndpoint lxMetricsEndpoint(
		PrometheusMeterRegistry registry,
		@Value("${lucidx.metrics.address:127.0.0.1}") String address,
		@Value("${lucidx.metrics.port:9400}") int port,
		@Value("${lucidx.metrics.token:}") String token
	) throws IOException {
		return new MetricsEndpoint(registry, address, port, token);
	}
}
