package com.lucidx.auth.config;
import java.time.Duration;

import feign.Request;
import feign.RequestInterceptor;
import feign.Retryer;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4jBulkheadConfigurationBuilder;
import org.springframework.cloud.circuitbreaker.resilience4j.Resilience4jBulkheadProvider;
import org.springframework.cloud.client.circuitbreaker.Customizer;
import org.springframework.cloud.openfeign.clientconfig.HttpClient5FeignConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.lucidx.common.resilience.HttpResilienceProperties;

@Configuration(proxyBeanMethods = false)
public class LxFeignConfiguration {
    @Bean
    public RequestInterceptor lxInternalTokenInterceptor(LxAuthProperties properties) {
        return new LxInternalTokenInterceptor(properties.getInternalToken());
    }

    @Bean
    public Request.Options lxFeignOptions(HttpResilienceProperties limits) {
        return new Request.Options(
            Duration.ofMillis(limits.connectTimeoutMs()),
            Duration.ofMillis(limits.responseTimeoutMs()),
            false
        );
    }

    @Bean
    public Retryer lxFeignRetryer() {
        return Retryer.NEVER_RETRY;
    }

    @Bean
    public HttpClient5FeignConfiguration.HttpClientBuilderCustomizer lxApacheTransport() {
        return builder -> builder.disableAutomaticRetries()
            .disableRedirectHandling()
            .disableCookieManagement();
    }

    @Bean
    FeignExecutionBudget lxFeignBudget(HttpResilienceProperties limits) {
        return new FeignExecutionBudget(limits);
    }

    @Bean
    public Customizer<Resilience4jBulkheadProvider> lxFeignBulkhead(HttpResilienceProperties limits) {
        return provider -> provider.configureDefault(id -> new Resilience4jBulkheadConfigurationBuilder()
            .bulkheadConfig(limits.bulkhead())
            .build());
    }
}
