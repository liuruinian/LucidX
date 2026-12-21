package com.lucidx.common.workflow.autoconfigure;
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

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name = "lucidx.extensions.workflow.enabled", havingValue = "true")
@Import(ExtensionSecurity.class)
@ImportAutoConfiguration
public class WorkflowAutoConfiguration {
    @Bean
    @DependsOnDatabaseInitialization
    ExtensionRegistration workflowResources(Flyway core) {
        var registration = new ExtensionRegistration("workflow", 110000, 110001, List.of());
        return registration.install(core);
    }

    @Bean
    DataScopeTable workflowDesignTable() {
        return DataScopeTable.standard("lx_workflow_design");
    }
}
