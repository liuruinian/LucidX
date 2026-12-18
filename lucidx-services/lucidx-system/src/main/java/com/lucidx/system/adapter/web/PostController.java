package com.lucidx.system.adapter.web;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.PostCreateCmd;
import com.lucidx.system.app.dto.PostPageQuery;
import com.lucidx.system.app.dto.PostUpdateCmd;
import com.lucidx.system.app.service.OrganizationCommandService;
import com.lucidx.system.app.service.OrganizationQueryService;
import com.lucidx.system.app.vo.OrganizationVO;
import com.lucidx.system.app.vo.PostVO;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/system/post")
public class PostController {
    private final OrganizationCommandService commands;
    private final OrganizationQueryService queries;

    public PostController(OrganizationCommandService commands, OrganizationQueryService queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping("/page")
    @PreAuthorize("hasAuthority('system:post:list')")
    public R<PageResult<PostVO>> page(@Valid PostPageQuery query) {
        return R.ok(queries.posts(query));
    }

    @GetMapping("/organizations")
    @PreAuthorize("hasAuthority('system:post:list')")
    public R<List<OrganizationVO>> organizations() {
        return R.ok(queries.organizationOptions());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('system:post:list')")
    public R<PostVO> detail(@PathVariable("id") long id) {
        return R.ok(queries.post(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:post:create')")
    public R<Long> create(@Valid @RequestBody PostCreateCmd cmd) {
        return R.ok(commands.createPost(cmd));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:post:update')")
    public R<Void> update(@Valid @RequestBody PostUpdateCmd cmd) {
        commands.updatePost(cmd);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:post:delete')")
    public R<Void> delete(@PathVariable("id") long id) {
        commands.deletePost(id);
        return R.ok();
    }
}
