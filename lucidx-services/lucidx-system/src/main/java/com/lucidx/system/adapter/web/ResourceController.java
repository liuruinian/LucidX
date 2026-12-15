package com.lucidx.system.adapter.web;

import com.lucidx.common.core.R;
import com.lucidx.system.app.dto.ResourceCreateCmd;
import com.lucidx.system.app.dto.ResourceUpdateCmd;
import com.lucidx.system.app.service.ResourceCommandService;
import com.lucidx.system.app.service.ResourceQueryService;
import com.lucidx.system.app.vo.ResourceVO;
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

import java.util.List;

/**
 * 资源树管理接口。
 *
 * <p>{@code /nav} 的权限是 {@code isAuthenticated()} 而不是具体 perms：
 * 任何登录用户都要能拿自己的菜单，返回内容由服务端按 JWT 权限过滤。</p>
 */
@RestController
@RequestMapping("/system/resource")
@Validated
public class ResourceController {

    private final ResourceCommandService resourceCommandService;
    private final ResourceQueryService resourceQueryService;

    public ResourceController(ResourceCommandService resourceCommandService,
                              ResourceQueryService resourceQueryService) {
        this.resourceCommandService = resourceCommandService;
        this.resourceQueryService = resourceQueryService;
    }

    @GetMapping("/tree")
    @PreAuthorize("hasAuthority('system:resource:list')")
    public R<List<ResourceVO>> tree() {
        return R.ok(resourceQueryService.tree());
    }

    @GetMapping("/nav")
    @PreAuthorize("isAuthenticated()")
    public R<List<ResourceVO>> nav() {
        return R.ok(resourceQueryService.nav());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:resource:create')")
    public R<Long> create(@Validated @RequestBody ResourceCreateCmd cmd) {
        return R.ok(resourceCommandService.create(cmd));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:resource:update')")
    public R<Void> update(@Validated @RequestBody ResourceUpdateCmd cmd) {
        resourceCommandService.update(cmd);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:resource:delete')")
    public R<Void> delete(@PathVariable("id") long id) {
        resourceCommandService.delete(id);
        return R.ok();
    }
}
