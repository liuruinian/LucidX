package com.lucidx.system.adapter.web;

import jakarta.validation.Valid;

import com.lucidx.common.core.R;
import com.lucidx.system.app.dto.UserMembershipCmd;
import com.lucidx.system.app.service.OrganizationQueryService;
import com.lucidx.system.app.service.UserMembershipService;
import com.lucidx.system.app.vo.OrganizationDirectoryVO;
import com.lucidx.system.app.vo.UserMembershipVO;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/system/user")
public class UserMembershipController {
	private final UserMembershipService memberships;
	private final OrganizationQueryService directory;

	public UserMembershipController(UserMembershipService memberships, OrganizationQueryService directory) {
		this.memberships = memberships;
		this.directory = directory;
	}

	@GetMapping("/membership-options")
	@PreAuthorize("hasAuthority('system:user:assign-membership')")
	public R<OrganizationDirectoryVO> options() {
		return R.ok(this.directory.directory());
	}

	@GetMapping("/{id}/membership")
	@PreAuthorize("hasAuthority('system:user:assign-membership')")
	public R<UserMembershipVO> detail(@PathVariable("id") long id) {
		return R.ok(this.memberships.detail(id));
	}

	@PutMapping("/{id}/membership")
	@PreAuthorize("hasAuthority('system:user:assign-membership')")
	public R<Void> replace(@PathVariable("id") long id, @Valid @RequestBody UserMembershipCmd cmd) {
		this.memberships.replace(id, cmd);
		return R.ok();
	}
}
