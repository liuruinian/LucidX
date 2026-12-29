package com.lucidx.bff.config;

import com.lucidx.common.resilience.BoundedWebClients;
import com.lucidx.common.resilience.Target;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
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
	WebClient authWebClient(
		@Qualifier("webClientBuilder") WebClient.Builder plain,
		@Qualifier("loadBalancedWebClientBuilder") WebClient.Builder loadBalanced,
		LxBffProperties properties,
		BoundedWebClients clients
	) {
		String url = properties.getAuth().getBaseUrl();
		WebClient.Builder builder = url.startsWith("lb://") ? loadBalanced : plain;
		return clients.build(Target.AUTH, builder.clone().baseUrl(url));
	}

	@Bean
	WebClient gatewayWebClient(
		@Qualifier("webClientBuilder") WebClient.Builder plain,
		@Qualifier("loadBalancedWebClientBuilder") WebClient.Builder loadBalanced,
		LxBffProperties properties,
		BoundedWebClients clients
	) {
		String url = properties.getGateway().getBaseUrl();
		WebClient.Builder builder = url.startsWith("lb://") ? loadBalanced : plain;
		return clients.build(Target.GATEWAY, builder.clone().baseUrl(url));
	}

	@Bean
	WebClient aiGatewayWebClient(
		@Qualifier("webClientBuilder") WebClient.Builder plain,
		@Qualifier("loadBalancedWebClientBuilder") WebClient.Builder loadBalanced,
		LxBffProperties properties,
		BoundedWebClients clients
	) {
		String url = properties.getGateway().getBaseUrl();
		WebClient.Builder builder = url.startsWith("lb://") ? loadBalanced : plain;
		return clients.build(Target.AI_GATEWAY, builder.clone().baseUrl(url));
	}

	@Bean
	ReactiveJwtDecoder bffJwtDecoder(LxBffProperties properties, BoundedWebClients clients) {
		NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder
			.withJwkSetUri(properties.getAuth().getJwksUri())
			.webClient(clients.build(Target.JWKS, WebClient.builder()))
			.build();
		decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.getAuth().getIssuer()));
		return decoder;
	}
}
