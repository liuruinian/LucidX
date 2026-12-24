package com.lucidx.system.adapter.web;

import java.util.List;

import jakarta.validation.Valid;

import com.lucidx.common.core.R;
import com.lucidx.system.app.dto.DepartmentCreateCmd;
import com.lucidx.system.app.dto.DepartmentUpdateCmd;
import com.lucidx.system.app.service.OrganizationCommandService;
import com.lucidx.system.app.service.OrganizationQueryService;
import com.lucidx.system.app.vo.DepartmentVO;
import com.lucidx.system.app.vo.OrganizationVO;
import org.jspecify.annotations.Nullable;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
		return R.ok(this.queries.departmentTree(id));
	}

	@GetMapping("/organizations")
	@PreAuthorize("hasAuthority('system:department:list')")
	public R<List<OrganizationVO>> organizations() {
		return R.ok(this.queries.organizationOptions());
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAuthority('system:department:list')")
	public R<DepartmentVO> detail(@PathVariable("id") long id) {
		return R.ok(this.queries.department(id));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('system:department:create')")
	public R<Long> create(@Valid @RequestBody DepartmentCreateCmd cmd) {
		return R.ok(this.commands.createDepartment(cmd));
	}

	@PutMapping
	@PreAuthorize("hasAuthority('system:department:update')")
	public R<Void> update(@Valid @RequestBody DepartmentUpdateCmd cmd) {
		this.commands.updateDepartment(cmd);
		return R.ok();
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:department:delete')")
	public R<Void> delete(@PathVariable("id") long id,
			@RequestParam(value = "expectedRevision", required = false) @Nullable String expectedRevision) {
		this.commands.deleteDepartment(id, expectedRevision);
		return R.ok();
	}

	@PreAuthorize("hasAuthority('system:department:delete')")
	public R<Void> delete(long id) {
		return delete(id, null);
	}
}
