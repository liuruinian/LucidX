package com.lucidx.system.adapter.web;

import jakarta.validation.Valid;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.OrganizationCreateCmd;
import com.lucidx.system.app.dto.OrganizationPageQuery;
import com.lucidx.system.app.dto.OrganizationUpdateCmd;
import com.lucidx.system.app.service.OrganizationCommandService;
import com.lucidx.system.app.service.OrganizationQueryService;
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
@RequestMapping("/system/organization")
public class OrganizationController {
	private final OrganizationCommandService commands;
	private final OrganizationQueryService queries;

	public OrganizationController(OrganizationCommandService commands, OrganizationQueryService queries) {
		this.commands = commands;
		this.queries = queries;
	}

	@GetMapping("/page")
	@PreAuthorize("hasAuthority('system:organization:list')")
	public R<PageResult<OrganizationVO>> page(@Valid OrganizationPageQuery query) {
		return R.ok(this.queries.organizations(query));
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAuthority('system:organization:list')")
	public R<OrganizationVO> detail(@PathVariable("id") long id) {
		return R.ok(this.queries.organization(id));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('system:organization:create')")
	public R<Long> create(@Valid @RequestBody OrganizationCreateCmd cmd) {
		return R.ok(this.commands.createOrganization(cmd));
	}

	@PutMapping
	@PreAuthorize("hasAuthority('system:organization:update')")
	public R<Void> update(@Valid @RequestBody OrganizationUpdateCmd cmd) {
		this.commands.updateOrganization(cmd);
		return R.ok();
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:organization:delete')")
	public R<Void> delete(@PathVariable("id") long id,
			@RequestParam(value = "expectedRevision", required = false) @Nullable String expectedRevision) {
		this.commands.deleteOrganization(id, expectedRevision);
		return R.ok();
	}

	@PreAuthorize("hasAuthority('system:organization:delete')")
	public R<Void> delete(long id) {
		return delete(id, null);
	}
}
