// lucidx-codegen:v1 system:asset
package com.lucidx.system.infrastructure.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.lucidx.common.permission.BusinessResources;
import com.lucidx.common.permission.DataScopeTable;
import com.lucidx.common.permission.FieldDefinition;
import com.lucidx.system.domain.model.entity.AssetFields;

@Configuration(proxyBeanMethods = false)
public class AssetConfiguration implements BusinessResources {
    @Override
    public int migrationVersion() {
        return 10;
    }

    @Override
    public String resourceSeed() {
        return "R__demo_asset_resource_seed.sql";
    }

    @Override
    public long menuId() {
        return 100000L;
    }

    @Override
    public String prefix() {
        return "system:asset";
    }

    @Override
    public List<FieldDefinition> fields() {
        return AssetFields.DEFINITIONS;
    }

    @Bean
    DataScopeTable assetTable() {
        return DataScopeTable.standard("lx_demo_asset");
    }
}
