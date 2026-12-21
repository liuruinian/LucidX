package com.lucidx.common.logging.autoconfigure;

import com.lucidx.common.logging.mdc.ReactiveTraceFilter;
import com.lucidx.common.logging.property.LxLoggingProperties;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.server.WebFilter;

@AutoConfiguration
@EnableConfigurationProperties(LxLoggingProperties.class)
@ConditionalOnClass(WebFilter.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnProperty(prefix = "lucidx.logging", name = {"enabled", "trace.enabled"}, matchIfMissing = true)
public class LxReactiveTraceAutoConfiguration {
	@Bean
	@ConditionalOnMissingBean
	public ReactiveTraceFilter lxReactiveTraceFilter(LxLoggingProperties properties) {
		return new ReactiveTraceFilter(properties.getTrace().isAcceptTraceparent());
	}
}
