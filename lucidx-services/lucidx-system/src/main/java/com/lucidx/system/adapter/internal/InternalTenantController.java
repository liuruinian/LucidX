package com.lucidx.system.adapter.internal;

import com.lucidx.api.system.RemoteTenantService;
import com.lucidx.api.system.SystemApiConstants;
import com.lucidx.api.system.dto.TenantInfoDTO;
import com.lucidx.common.core.R;
import com.lucidx.system.app.service.TenantQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 租户内部契约实现（供 lucidx-auth 登录链路调用）。
 *
 * <p>路径与 {@link RemoteTenantService} 的 {@code @FeignClient} 声明逐字对应；
 * 这里把映射注解重新写一遍而不是依赖接口继承，是为了让"服务端暴露了什么"在 Controller 里一眼可见，
 * 否则排查 404 时要同时看契约模块与被调用方两处。</p>
 *
 * <p>鉴权由 {@code InternalTokenFilter} 统一处理（{@code /internal/**}），
 * 本类不加 {@code @PreAuthorize}：内部调用没有 JWT。</p>
 */
@RestController
@RequestMapping(SystemApiConstants.INTERNAL_PREFIX + "/tenant")
public class InternalTenantController implements RemoteTenantService {

    private final TenantQueryService tenantQueryService;

    public InternalTenantController(TenantQueryService tenantQueryService) {
        this.tenantQueryService = tenantQueryService;
    }

    @Override
    @GetMapping("/by-code")
    public R<TenantInfoDTO> findByCode(@RequestParam("tenantCode") String tenantCode) {
        return R.ok(tenantQueryService.snapshotByCode(tenantCode));
    }

    @Override
    @GetMapping("/{tenantId}")
    public R<TenantInfoDTO> findById(@PathVariable("tenantId") Long tenantId) {
        return R.ok(tenantQueryService.snapshotById(tenantId));
    }
}
