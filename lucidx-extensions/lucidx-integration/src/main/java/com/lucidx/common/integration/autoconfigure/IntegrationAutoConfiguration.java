package com.lucidx.common.integration.autoconfigure;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import com.lucidx.common.permission.DataScopeTable;
import com.lucidx.extension.ExtensionRegistration;
import com.lucidx.extension.ExtensionSecurity;

@AutoConfiguration(afterName = "com.lucidx.common.security.autoconfigure.LxSecurityAutoConfiguration")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name = "lucidx.extensions.integration.enabled", havingValue = "true")
@Import(ExtensionSecurity.class)
@ImportAutoConfiguration
public class IntegrationAutoConfiguration {
    @Bean
    @DependsOnDatabaseInitialization
    ExtensionRegistration integrationResources(Flyway core) {
        var registration = new ExtensionRegistration("integration", 140000, 140001, List.of());
        return registration.install(core);
    }

    @Bean
    DataScopeTable integrationGrantTable() {
        return DataScopeTable.standard("lx_integration_grant");
    }
}
