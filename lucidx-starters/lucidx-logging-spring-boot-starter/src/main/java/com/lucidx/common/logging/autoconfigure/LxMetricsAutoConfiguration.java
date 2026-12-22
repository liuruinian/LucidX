package com.lucidx.common.logging.autoconfigure;

import java.io.IOException;

import com.lucidx.common.logging.metrics.MetricsEndpoint;
import com.lucidx.common.logging.property.MetricsProperties;
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@AutoConfiguration
@EnableConfigurationProperties(MetricsProperties.class)
@ConditionalOnClass(PrometheusMeterRegistry.class)
@ConditionalOnMissingBean(MetricsEndpoint.class)
@ConditionalOnWebApplication
@ConditionalOnProperty(prefix = "lucidx.metrics", name = "enabled", havingValue = "true")
public class LxMetricsAutoConfiguration {
	@Bean(initMethod = "start", destroyMethod = "close")
	public MetricsEndpoint lxMetricsEndpoint(
		PrometheusMeterRegistry registry,
		MetricsProperties properties
	) throws IOException {
		return new MetricsEndpoint(registry, properties);
	}
}
