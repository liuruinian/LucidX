// lucidx-codegen:v1 system:asset
package com.lucidx.system.app.service;

import java.util.LinkedHashMap;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.system.app.dto.AssetPageQuery;
import com.lucidx.system.app.vo.AssetVO;
import com.lucidx.system.domain.gateway.AssetGateway;
import com.lucidx.system.domain.model.entity.Asset;
import com.lucidx.system.domain.model.entity.AssetFields;

@Service
@Transactional(readOnly = true)
@ConditionalOnProperty(name = "lucidx.business.asset.enabled", havingValue = "true")
public class AssetQueryService {
    private final AssetGateway gateway;

    private final FieldGuard fields;

    public AssetQueryService(AssetGateway gateway, FieldGuard fields) {
        this.gateway = gateway;
        this.fields = fields;
    }

    public PageResult<AssetVO> page(AssetPageQuery query) {
        var page = gateway.page(query.getCode(), query.getPageNum(), query.getPageSize());
        var policy = fields.policy("system:asset:list");
        var records = page.records().stream()
            .map(row -> project(row, policy))
            .toList();
        return PageResult.of(records, page.total(), page.pageNum(), page.pageSize());
    }

    public AssetVO detail(long id) {
        var row = gateway.find(id)
            .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND));
        return project(row, fields.policy("system:asset:list"));
    }

    private AssetVO project(Asset row, FieldPolicySnapshot policy) {
        var values = new LinkedHashMap<String, Object>();
        values.put("email", row.email());
        var visible = fields.project(values, AssetFields.DEFINITIONS, policy);
        return new AssetVO(
            row.id(),
            row.code(),
            row.name(),
            row.quantity(),
            row.enabled(),
            (String) visible.get("email")
        );
    }
}
