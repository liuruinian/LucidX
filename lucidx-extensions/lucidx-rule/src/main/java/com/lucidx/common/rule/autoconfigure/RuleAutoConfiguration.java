package com.lucidx.common.rule.autoconfigure;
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
@ConditionalOnProperty(name = "lucidx.extensions.rule.enabled", havingValue = "true")
@Import(ExtensionSecurity.class)
@ImportAutoConfiguration
public class RuleAutoConfiguration {
    @Bean
    @DependsOnDatabaseInitialization
    ExtensionRegistration ruleResources(Flyway core) {
        var registration = new ExtensionRegistration("rule", 130000, 130001, List.of());
        return registration.install(core);
    }

    @Bean
    DataScopeTable ruleProgramTable() {
        return DataScopeTable.standard("lx_rule_program");
    }
}
