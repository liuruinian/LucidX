// lucidx-codegen:v1 system:asset
package com.lucidx.system.adapter.web;

import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.AssetPageQuery;
import com.lucidx.system.app.dto.AssetSaveCmd;
import com.lucidx.system.app.service.AssetCommandService;
import com.lucidx.system.app.service.AssetQueryService;
import com.lucidx.system.app.vo.AssetVO;

@RestController
@RequestMapping("/system/asset")
@ConditionalOnProperty(name = "lucidx.business.asset.enabled", havingValue = "true")
public class AssetController {
    private final AssetCommandService commands;

    private final AssetQueryService queries;

    public AssetController(AssetCommandService commands, AssetQueryService queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping("/page")
    @PreAuthorize("hasAuthority('system:asset:list')")
    public R<PageResult<AssetVO>> page(@Valid AssetPageQuery query) {
        return R.ok(queries.page(query));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('system:asset:list')")
    public R<AssetVO> detail(@PathVariable("id") long id) {
        return R.ok(queries.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:asset:create')")
    public R<Long> create(@Valid @RequestBody AssetSaveCmd command) {
        return R.ok(commands.create(command));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('system:asset:update')")
    public R<Void> update(@PathVariable("id") long id, @Valid @RequestBody AssetSaveCmd command) {
        commands.update(id, command);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:asset:delete')")
    public R<Void> delete(@PathVariable("id") long id) {
        commands.delete(id);
        return R.ok();
    }
}
