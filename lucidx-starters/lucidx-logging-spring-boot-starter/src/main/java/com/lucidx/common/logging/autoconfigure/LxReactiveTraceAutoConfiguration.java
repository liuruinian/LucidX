package com.lucidx.common.logging.autoconfigure;

import com.lucidx.common.logging.mdc.ReactiveTraceFilter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.server.WebFilter;

@AutoConfiguration
@ConditionalOnClass(WebFilter.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnProperty(prefix = "lucidx.logging", name = {"enabled", "trace.enabled"}, matchIfMissing = true)
public class LxReactiveTraceAutoConfiguration {
	@Bean
	@ConditionalOnMissingBean
	public ReactiveTraceFilter lxReactiveTraceFilter(
		@Value("${lucidx.logging.trace.accept-traceparent:false}") boolean acceptTraceparent
	) {
		return new ReactiveTraceFilter(acceptTraceparent);
	}
}
