package com.lucidx.system.domain.gateway;

import com.lucidx.system.domain.model.entity.OidcBinding;

import java.util.List;
import java.util.Optional;

/**
 * OIDC 身份绑定持久化端口。所有方法显式携带 tenantId，调用方必须已完成租户与用户归属校验。
 */
public interface OidcBindingGateway {

    Optional<Long> findUserId(long tenantId, String issuer, String subject);

    List<OidcBinding> listByUser(long tenantId, long userId);

    void insert(long tenantId, long userId, String issuer, String subject);

    boolean delete(long tenantId, long userId, String issuer, String subject);

    void deleteByUser(long tenantId, long userId);
}
