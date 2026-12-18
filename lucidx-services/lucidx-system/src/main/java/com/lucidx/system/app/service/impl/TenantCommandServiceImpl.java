package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.dto.TenantCreateCmd;
import com.lucidx.system.app.dto.TenantStatusCmd;
import com.lucidx.system.app.dto.TenantUpdateCmd;
import com.lucidx.system.app.event.TenantAccessChangedEvent;
import com.lucidx.system.app.service.TenantCommandService;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.OrganizationGateway;
import com.lucidx.system.domain.model.entity.Tenant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 租户写用例实现。
 *
 * <p>事务边界在这一层：领域对象只做内存校验与状态转换，不感知事务；
 * 仓储实现只管单表单次 SQL。</p>
 */
@Service
public class TenantCommandServiceImpl implements TenantCommandService {

    private final TenantGateway tenantGateway;
    private final ApplicationEventPublisher eventPublisher;
    private final OrganizationGateway organizations;

    public TenantCommandServiceImpl(TenantGateway tenantGateway, ApplicationEventPublisher eventPublisher,
                                    OrganizationGateway organizations) {
        this.tenantGateway = tenantGateway;
        this.eventPublisher = eventPublisher;
        this.organizations = organizations;
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation="system:tenant:create", targetType="TENANT", fromResult=true, tenantFromTarget=true)
    public long create(TenantCreateCmd cmd) {
        // 先查一次只是为了给出友好的重复提示；真正的唯一性由库里的部分唯一索引保证
        if (tenantGateway.existsByCode(cmd.getTenantCode())) {
            throw new ServiceException(ErrorCode.CONFLICT, "租户编码已存在: " + cmd.getTenantCode());
        }
        Tenant tenant = Tenant.create(
                IdGenerator.nextId(),
                cmd.getTenantCode(),
                cmd.getTenantName(),
                cmd.getTenantType(),
                cmd.getIsolationMode(),
                cmd.getSchemaName(),
                cmd.getDsKey(),
                cmd.getExpireAt(),
                cmd.getMaxUsers(),
                cmd.getContactPerson(),
                cmd.getContactPhone(),
                cmd.getBoundDomain());
        tenantGateway.insert(tenant);
        return tenant.getId();
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation="system:tenant:update", targetType="TENANT", tenantFromTarget=true)
    public void update(TenantUpdateCmd cmd) {
        Tenant tenant = require(cmd.getId());
        if (cmd.getTenantName() != null && !cmd.getTenantName().isBlank()) {
            tenant = tenant.rename(cmd.getTenantName());
        }
        // 有效期与人数上限按「整体覆盖」处理：null 表示清空限制，而不是"不修改"
        tenant = tenant.limit(cmd.getExpireAt(), cmd.getMaxUsers());
        tenant = tenant.updateContact(cmd.getContactPerson(), cmd.getContactPhone(), cmd.getBoundDomain());
        tenantGateway.update(tenant);
        eventPublisher.publishEvent(new TenantAccessChangedEvent(tenant.getId()));
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation="system:tenant:status", targetType="TENANT", tenantFromTarget=true)
    public void changeStatus(TenantStatusCmd cmd) {
        Tenant tenant = require(cmd.getId());
        Tenant changed = tenant.changeStatus(cmd.getStatus());
        if (changed == tenant) {
            // 幂等：目标状态与当前一致，不递增版本，避免把在线用户无故踢下线
            return;
        }
        tenantGateway.update(changed);
        eventPublisher.publishEvent(new TenantAccessChangedEvent(changed.getId()));
    }

    @Override
    @Transactional
    @com.lucidx.common.audit.Audited(operation="system:tenant:delete", targetType="TENANT", tenantFromTarget=true)
    public void delete(long tenantId) {
        Tenant tenant = require(tenantId);
        tenant.checkDeletable();
        var references = organizations.listByTenant(tenantId);
        if (!references.isEmpty()) {
            throw new ServiceException(ErrorCode.OPERATION_REJECTED,
                    "租户仍包含组织，请先清理：" + references.stream().map(value -> value.name()).toList());
        }
        tenantGateway.deleteById(tenantId);
        eventPublisher.publishEvent(new TenantAccessChangedEvent(tenantId));
    }

    private Tenant require(long tenantId) {
        return tenantGateway.findById(tenantId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "租户不存在: " + tenantId));
    }
}
