package com.lucidx.system.adapter.web;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.RoleCreateCmd;
import com.lucidx.system.app.dto.RolePageQuery;
import com.lucidx.system.app.dto.RoleResourceCmd;
import com.lucidx.system.app.dto.RoleUpdateCmd;
import com.lucidx.system.app.service.RoleCommandService;
import com.lucidx.system.app.service.RoleQueryService;
import com.lucidx.system.app.vo.RoleDiffVO;
import com.lucidx.system.app.vo.RoleVO;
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
 * 角色管理接口。
 *
 * <p>授权提交的是「勾选节点」，服务端在 {@code RoleCommandService} 里做写时展开；
 * 预览接口走同一套展开逻辑，保证"看到的差集"与"落库的结果"用的是同一份计算。</p>
 */
@RestController
@RequestMapping("/system/role")
@Validated
public class RoleController {

    private final RoleCommandService roleCommandService;
    private final RoleQueryService roleQueryService;
    private final com.lucidx.system.app.service.OrganizationQueryService organizations;

    public RoleController(RoleCommandService roleCommandService, RoleQueryService roleQueryService,
                          com.lucidx.system.app.service.OrganizationQueryService organizations) {
        this.organizations = organizations;
        this.roleCommandService = roleCommandService;
        this.roleQueryService = roleQueryService;
    }

    @GetMapping("/scope-options")
    @PreAuthorize("hasAuthority('system:role:list')")
    public R<com.lucidx.system.app.vo.OrganizationDirectoryVO> scopeOptions() {
        var directory = organizations.directory();
        return R.ok(new com.lucidx.system.app.vo.OrganizationDirectoryVO(
                directory.organizations(), directory.departments(), java.util.List.of()));
    }

    @GetMapping("/page")
    @PreAuthorize("hasAuthority('system:role:list')")
    public R<PageResult<RoleVO>> page(@Valid RolePageQuery query) {
        return R.ok(roleQueryService.page(query));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('system:role:list')")
    public R<RoleVO> detail(@PathVariable("id") long id) {
        return R.ok(roleQueryService.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:role:create')")
    public R<Long> create(@Validated @RequestBody RoleCreateCmd cmd) {
        return R.ok(roleCommandService.create(cmd));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:role:update')")
    public R<Void> update(@Validated @RequestBody RoleUpdateCmd cmd) {
        roleCommandService.update(cmd);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:role:delete')")
    public R<Void> delete(@PathVariable("id") long id) {
        roleCommandService.delete(id);
        return R.ok();
    }

    @PutMapping("/{id}/resources")
    @PreAuthorize("hasAuthority('system:role:assign')")
    public R<Integer> assignResources(@PathVariable("id") long id,
                                      @Validated @RequestBody RoleResourceCmd cmd) {
        return R.ok(roleCommandService.assignResources(id, cmd.getResourceIds()));
    }

    @PostMapping("/{id}/resources/preview")
    @PreAuthorize("hasAuthority('system:role:assign')")
    public R<RoleDiffVO> previewResources(@PathVariable("id") long id,
                                          @Validated @RequestBody RoleResourceCmd cmd) {
        return R.ok(roleCommandService.previewResources(id, cmd.getResourceIds()));
    }
}
