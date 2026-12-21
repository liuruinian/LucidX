package com.lucidx.system.app.service;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import com.lucidx.system.app.dto.ProvisionTenantCmd;
import com.lucidx.system.app.vo.ProvisioningVO;

public interface TenantProvisioningService {
    /**
     * 同一平台操作员重放同一请求可取回原结果。请求内容或操作员发生变化则拒绝复用幂等键。
     */
    ProvisioningVO provision(@NotNull UUID requestId, @Valid @NotNull ProvisionTenantCmd command);
}
