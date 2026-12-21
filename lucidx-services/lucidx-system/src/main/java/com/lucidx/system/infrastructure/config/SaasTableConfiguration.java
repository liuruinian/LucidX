package com.lucidx.system.infrastructure.config;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.lucidx.common.permission.DataScopeTable;

@Configuration(proxyBeanMethods = false)
public class SaasTableConfiguration {
    @Bean
    DataScopeTable fileTable() {
        return DataScopeTable.standard("lx_file_object");
    }

    @Bean
    DataScopeTable inboxTable() {
        return DataScopeTable.standard("lx_notify_inbox");
    }
}
