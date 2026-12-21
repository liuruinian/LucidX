// lucidx-codegen:v1 system:asset
package com.lucidx.system.app.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.AssetSaveCmd;
import com.lucidx.system.domain.gateway.AssetGateway;
import com.lucidx.system.domain.model.entity.Asset;

@Service
@ConditionalOnProperty(name = "lucidx.business.asset.enabled", havingValue = "true")
public class AssetCommandService {
    private final AssetGateway gateway;

    private final FieldGuard fields;

    public AssetCommandService(AssetGateway gateway, FieldGuard fields) {
        this.gateway = gateway;
        this.fields = fields;
    }

    @Transactional
    @Audited(operation = "system:asset:create", targetType = "ASSET", fromResult = true)
    public long create(AssetSaveCmd command) {
        writable();
        fields.requireWritable("system:asset:create", command.submitted());

        long id = IdGenerator.nextId();
        gateway.insert(entity(id, command));
        return id;
    }

    @Transactional
    @Audited(operation = "system:asset:update", targetType = "ASSET")
    public void update(long id, AssetSaveCmd command) {
        writable();
        fields.requireWritable("system:asset:update", command.submitted());
        gateway.update(entity(id, command), command.submitted());
    }

    @Transactional
    @Audited(operation = "system:asset:delete", targetType = "ASSET")
    public void delete(long id) {
        writable();
        gateway.delete(id);
    }

    private Asset entity(long id, AssetSaveCmd command) {
        return new Asset(
            id,
            command.getCode(),
            command.getName(),
            command.getQuantity(),
            command.getEnabled(),
            command.getEmail()
        );
    }

    private void writable() {
        if (TenantContextHolder.require().platformWide()) {
            throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED);
        }
    }
}
