package com.lucidx.system.adapter.security;

import com.lucidx.common.security.handler.LxJsonAuthenticationEntryPoint;
import com.lucidx.system.app.service.DeveloperPortalService;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/** 开发者门户独立安全链；与管理端 JWT/BFF 会话完全分离。 */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
@ConditionalOnProperty(name = "lucidx.developer-portal.enabled", havingValue = "true")
public class DeveloperPortalSecurityConfiguration {

	@Bean
	@Order(1)
	SecurityFilterChain developerPortalSecurityFilterChain(HttpSecurity http,
			DeveloperPortalService portal, LxJsonAuthenticationEntryPoint entryPoint) throws Exception {
		return http
			.securityMatcher("/openapi/developer/**")
			.csrf(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.httpBasic(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
			.exceptionHandling(handling -> handling.authenticationEntryPoint(entryPoint))
			.addFilterBefore(new ApiKeyHmacAuthenticationFilter(portal, entryPoint),
				UsernamePasswordAuthenticationFilter.class)
			.build();
	}
}
