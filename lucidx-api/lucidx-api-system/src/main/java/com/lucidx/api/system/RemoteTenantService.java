package com.lucidx.api.system;

import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.api.system.fallback.RemoteTenantServiceFallbackFactory;
import com.lucidx.common.core.R;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 租户内部契约：认证链路查询租户描述、状态与会话版本。
 *
 * <p>实现方要求：走 {@code /internal/system/tenant}，校验
 * {@code X-Lx-Internal-Token}；查询必须标 {@code @TenantIgnore(CROSS_TENANT_QUERY)}，
 * 否则会因为没有租户上下文而直接抛 {@code TENANT_REQUIRED}。</p>
 */
@FeignClient(
        name = SystemApiConstants.SERVICE_NAME,
        contextId = "remoteTenantService",
        path = SystemApiConstants.INTERNAL_PREFIX + "/tenant",
        fallbackFactory = RemoteTenantServiceFallbackFactory.class)
public interface RemoteTenantService {

    /**
     * 按编码查租户：登录时前端只给出企业编码。
     *
     * @return 租户不存在时返回 {@code R.code=1002}，不要返回 401——
     *         「企业编码错误」与「密码错误」必须区分，否则用户永远不知道输错了什么
     */
    @GetMapping("/by-code")
    R<TenantInfoDTO> findByCode(@RequestParam("tenantCode") String tenantCode);

    /** 按主键查租户：网关刷新路由、会话校验用 */
    @GetMapping("/{tenantId}")
    R<TenantInfoDTO> findById(@PathVariable("tenantId") Long tenantId);
}
