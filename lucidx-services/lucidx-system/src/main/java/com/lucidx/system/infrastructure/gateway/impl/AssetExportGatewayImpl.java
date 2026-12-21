package com.lucidx.system.infrastructure.gateway.impl;
import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.lucidx.common.datascope.LxDataScopeInnerInterceptor;
import com.lucidx.system.domain.gateway.AssetExportGateway;
import com.lucidx.system.domain.model.entity.Asset;
import com.lucidx.system.infrastructure.converter.AssetConverter;
import com.lucidx.system.infrastructure.mapper.AssetExportMapper;

@Component
@ConditionalOnProperty(name = "lucidx.business.asset.enabled", havingValue = "true")
public class AssetExportGatewayImpl implements AssetExportGateway {
    private final AssetExportMapper mapper;

    public AssetExportGatewayImpl(AssetExportMapper mapper, LxDataScopeInnerInterceptor requiredInterceptor) {
        this.mapper = mapper;
    }

    @Override
    public List<Long> listedAfter(long after, int limit) {
        return mapper.listedAfter(after, limit);
    }

    @Override
    public List<Asset> exportable(List<Long> listedIds) {
        return mapper.exportable(listedIds).stream()
            .map(AssetConverter::toDomain)
            .toList();
    }
}
