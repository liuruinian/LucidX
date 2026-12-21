package com.lucidx.integration.infrastructure;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;

import com.lucidx.common.core.config.ProductionSettings;
import com.lucidx.common.storage.ObjectStore;
import com.lucidx.integration.infrastructure.mapper.IntegrationMapper;

@Configuration(proxyBeanMethods = false)
@MapperScan(basePackageClasses = IntegrationMapper.class)
@Import(DatabaseGrants.class)
public class IntegrationInfrastructure {
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(name = "lucidx.extensions.integration.archive", havingValue = "true")
    ArchiveTransport archiveTransport(ObjectStore store) {
        return new ArchiveTransport(store);
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    @ConditionalOnProperty(name = "lucidx.extensions.integration.sms", havingValue = "true")
    SmsTransport smsTransport(Environment environment) {
        boolean production = ProductionSettings.production(environment.getActiveProfiles(), environment.getDefaultProfiles());
        String target = environment.getRequiredProperty("lucidx.extensions.integration.sms-endpoint");
        String token = environment.getRequiredProperty("lucidx.extensions.integration.sms-token");
        return new SmsTransport(target, token, production);
    }
}
