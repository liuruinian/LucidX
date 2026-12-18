package com.lucidx.system.infrastructure.gateway.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.gateway.OidcBindingGateway;
import com.lucidx.system.domain.model.entity.OidcBinding;
import com.lucidx.system.infrastructure.mapper.OidcBindingMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * OIDC 绑定持久化适配。重复的 issuer+subject 拒绝覆盖，由管理员显式解绑后重新绑定。
 */
@Component
public class OidcBindingGatewayImpl implements OidcBindingGateway {

    private final OidcBindingMapper mapper;

    public OidcBindingGatewayImpl(OidcBindingMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public Optional<Long> findUserId(long tenantId, String issuer, String subject) {
        return Optional.ofNullable(mapper.selectUserId(tenantId, issuer, subject));
    }

    @Override
    public List<OidcBinding> listByUser(long tenantId, long userId) {
        return mapper.selectByUser(tenantId, userId).stream()
            .map(row -> new OidcBinding(row.getIssuer(), row.getSubject(), row.getCreatedAt().toInstant()))
            .toList();
    }

    @Override
    public void insert(long tenantId, long userId, String issuer, String subject) {
        try {
            mapper.insert(tenantId, userId, issuer, subject);
        } catch (DuplicateKeyException error) {
            throw new ServiceException(ErrorCode.CONFLICT, "该企业身份已绑定本租户用户，请先解绑原绑定");
        }
    }

    @Override
    public boolean delete(long tenantId, long userId, String issuer, String subject) {
        return mapper.delete(tenantId, userId, issuer, subject) > 0;
    }

    @Override
    public void deleteByUser(long tenantId, long userId) {
        mapper.deleteByUser(tenantId, userId);
    }
}
