package com.lucidx.integration.adapter.web;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

import com.lucidx.common.core.config.ProductionSettings;
import com.lucidx.integration.app.IntegrationService;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "lucidx.extensions.integration.open", havingValue = "true")
@Import(OpenStatusController.class)
public class OpenStatusSecurity {
    @Bean
    @Order(0)
    SecurityFilterChain openStatusChain(
        HttpSecurity http,
        @Qualifier("lxSecurityFilterChain") SecurityFilterChain requiredHostChain,
        IntegrationService service,
        Environment environment
    ) throws Exception {
        var proof = environment.getRequiredProperty("lucidx.extensions.integration.edge-token");
        if (proof.equals(environment.getProperty("lucidx.system.internal.token"))
            || proof.equals(environment.getProperty("lucidx.apikey.apisix-admin-key"))
            || proof.equals(environment.getProperty("lucidx.extensions.integration.sms-token"))) {
            throw new IllegalStateException("开放接口必须使用独立凭据");
        }
        boolean production = ProductionSettings.production(environment.getActiveProfiles(), environment.getDefaultProfiles());
        var filter = new EdgeFilter(service, proof, production);
        var matcher = PathPatternRequestMatcher.pathPattern(HttpMethod.GET, OpenStatusController.PATH);
        return http.securityMatcher(matcher)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(filter, AnonymousAuthenticationFilter.class)
            .authorizeHttpRequests(auth -> auth.anyRequest().hasAuthority("open:integration:status"))
            .build();
    }
}
