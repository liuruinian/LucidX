package com.lucidx.system.adapter.web;

import com.lucidx.common.core.R;
import com.lucidx.system.app.dto.DepartmentCreateCmd;
import com.lucidx.system.app.dto.DepartmentUpdateCmd;
import com.lucidx.system.app.service.OrganizationCommandService;
import com.lucidx.system.app.service.OrganizationQueryService;
import com.lucidx.system.app.vo.DepartmentVO;
import com.lucidx.system.app.vo.OrganizationVO;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/system/department")
public class DepartmentController {
    private final OrganizationCommandService commands;
    private final OrganizationQueryService queries;

    public DepartmentController(OrganizationCommandService commands, OrganizationQueryService queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping("/tree")
    @PreAuthorize("hasAuthority('system:department:list')")
    public R<List<DepartmentVO>> tree(@RequestParam("organizationId") long id) {
        return R.ok(queries.departmentTree(id));
    }

    @GetMapping("/organizations")
    @PreAuthorize("hasAuthority('system:department:list')")
    public R<List<OrganizationVO>> organizations() {
        return R.ok(queries.organizationOptions());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('system:department:list')")
    public R<DepartmentVO> detail(@PathVariable("id") long id) {
        return R.ok(queries.department(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:department:create')")
    public R<Long> create(@Valid @RequestBody DepartmentCreateCmd cmd) {
        return R.ok(commands.createDepartment(cmd));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:department:update')")
    public R<Void> update(@Valid @RequestBody DepartmentUpdateCmd cmd) {
        commands.updateDepartment(cmd);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:department:delete')")
    public R<Void> delete(@PathVariable("id") long id) {
        commands.deleteDepartment(id);
        return R.ok();
    }
}
