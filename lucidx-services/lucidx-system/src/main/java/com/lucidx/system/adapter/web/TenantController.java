package com.lucidx.system.adapter.web;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.TenantCreateCmd;
import com.lucidx.system.app.dto.TenantPageQuery;
import com.lucidx.system.app.dto.TenantStatusCmd;
import com.lucidx.system.app.dto.TenantUpdateCmd;
import com.lucidx.system.app.service.TenantCommandService;
import com.lucidx.system.app.service.TenantQueryService;
import com.lucidx.system.app.vo.TenantVO;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 租户管理接口。
 *
 * <p>权限标识与资源树种子里的 API 行完全一致（{@code system:tenant:*}），
 * 这样"按钮能看到"与"接口能调通"永远同进同退。</p>
 *
 * <p>返回值一律是 {@code R<T>}：业务异常走 HTTP 200 + 业务码，只有 401/403/500 才用状态码。</p>
 */
@RestController
@RequestMapping("/system/tenant")
@Validated
public class TenantController {

    private final TenantCommandService tenantCommandService;
    private final TenantQueryService tenantQueryService;

    public TenantController(TenantCommandService tenantCommandService, TenantQueryService tenantQueryService) {
        this.tenantCommandService = tenantCommandService;
        this.tenantQueryService = tenantQueryService;
    }

    @GetMapping("/page")
    @PreAuthorize("hasAuthority('system:tenant:list')")
    public R<PageResult<TenantVO>> page(@Valid TenantPageQuery query) {
        return R.ok(tenantQueryService.page(query));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('system:tenant:list')")
    public R<TenantVO> detail(@PathVariable("id") long id) {
        return R.ok(tenantQueryService.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:tenant:create')")
    public R<Long> create(@Validated @RequestBody TenantCreateCmd cmd) {
        return R.ok(tenantCommandService.create(cmd));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:tenant:update')")
    public R<Void> update(@Validated @RequestBody TenantUpdateCmd cmd) {
        tenantCommandService.update(cmd);
        return R.ok();
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasAuthority('system:tenant:update')")
    public R<Void> changeStatus(@PathVariable("id") long id, @Validated @RequestBody TenantStatusCmd cmd) {
        // 路径上的 id 是唯一事实源：请求体里的 id 被覆盖，避免"路径改 A、身体改 B"的越权
        cmd.setId(id);
        tenantCommandService.changeStatus(cmd);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:tenant:delete')")
    public R<Void> delete(@PathVariable("id") long id) {
        tenantCommandService.delete(id);
        return R.ok();
    }
}
