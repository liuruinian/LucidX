package com.lucidx.common.report.autoconfigure;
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
import com.lucidx.report.ReportFields;

@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(name = "lucidx.extensions.report.enabled", havingValue = "true")
@Import(ExtensionSecurity.class)
@ImportAutoConfiguration
public class ReportAutoConfiguration {
    @Bean
    @DependsOnDatabaseInitialization
    ExtensionRegistration reportResources(Flyway core) {
        var registration = new ExtensionRegistration("report", 120000, 120001, ReportFields.DEFINITIONS);
        return registration.install(core);
    }

    @Bean
    DataScopeTable reportDesignTable() {
        return DataScopeTable.standard("lx_report_design");
    }

    @Bean
    DataScopeTable reportEntryTable() {
        return DataScopeTable.standard("lx_report_entry");
    }
}
