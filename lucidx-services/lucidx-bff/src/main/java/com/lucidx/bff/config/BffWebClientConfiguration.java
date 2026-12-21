package com.lucidx.bff.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration(proxyBeanMethods = false)
public class BffWebClientConfiguration {

    @Bean
    WebClient.Builder webClientBuilder() {
        return WebClient.builder();
    }

    @Bean
    @LoadBalanced
    WebClient.Builder loadBalancedWebClientBuilder() {
        return WebClient.builder();
    }

    @Bean
    WebClient authWebClient(@Qualifier("webClientBuilder") WebClient.Builder plain,
                            @Qualifier("loadBalancedWebClientBuilder") WebClient.Builder loadBalanced,
                            LxBffProperties properties) {
        WebClient.Builder builder = (properties.getAuth().getBaseUrl().startsWith("lb://")
            ? loadBalanced : plain).clone();
        return builder.baseUrl(properties.getAuth().getBaseUrl())
            .build();
    }

    @Bean
    WebClient gatewayWebClient(@Qualifier("webClientBuilder") WebClient.Builder plain,
                               @Qualifier("loadBalancedWebClientBuilder") WebClient.Builder loadBalanced,
                               LxBffProperties properties) {
        WebClient.Builder builder = (properties.getGateway().getBaseUrl().startsWith("lb://")
            ? loadBalanced : plain).clone();
        return builder.baseUrl(properties.getGateway().getBaseUrl())
            .build();
    }

    @Bean
    ReactiveJwtDecoder bffJwtDecoder(LxBffProperties properties) {
        var decoder = NimbusReactiveJwtDecoder.withJwkSetUri(properties.getAuth().getJwksUri()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.getAuth().getIssuer()));
        return decoder;
    }
}
