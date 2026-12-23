package com.lucidx.system.adapter.web;

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import com.lucidx.common.core.R;
import com.lucidx.common.web.filter.XssRequestWrapper;
import com.lucidx.system.app.dto.TenantCreateCmd;
import com.lucidx.system.app.dto.TenantPageQuery;
import com.lucidx.system.app.dto.TenantStatusCmd;
import com.lucidx.system.app.dto.TenantUpdateCmd;
import com.lucidx.system.app.service.TenantCommandService;
import com.lucidx.system.app.service.TenantProvisioningService;
import com.lucidx.system.app.service.TenantQueryService;
import com.lucidx.system.app.vo.TenantDeletionVO;
import com.lucidx.system.app.vo.TenantPageVO;
import com.lucidx.system.app.vo.TenantVO;
import org.jspecify.annotations.Nullable;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.WebUtils;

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
	private final boolean provisioningEnabled;

	public TenantController(TenantCommandService tenantCommandService, TenantQueryService tenantQueryService,
			Optional<TenantProvisioningService> provisioning) {
		this.tenantCommandService = tenantCommandService;
		this.tenantQueryService = tenantQueryService;
		this.provisioningEnabled = provisioning.isPresent();
	}

	@GetMapping("/page")
	@PreAuthorize("hasAuthority('system:tenant:list')")
	public R<TenantPageVO> page(@Valid TenantPageQuery query, HttpServletRequest request) {
		// 仅恢复查询文本经公共请求包装器添加的一层转义，用作参数化查询的匹配值。
		if (query.getKeyword() != null && WebUtils.getNativeRequest(request, XssRequestWrapper.class) != null) {
			query.setKeyword(HtmlUtils.htmlUnescape(query.getKeyword()));
		}
		return R.ok(TenantPageVO.from(this.tenantQueryService.page(query), this.provisioningEnabled));
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAuthority('system:tenant:list')")
	public R<TenantVO> detail(@PathVariable("id") long id) {
		return R.ok(this.tenantQueryService.detail(id));
	}

	@GetMapping(value = "/{id}", params = "view=deletion")
	@PreAuthorize("hasAuthority('system:tenant:list') and hasAuthority('system:tenant:delete')")
	public R<TenantDeletionVO> deletion(@PathVariable("id") long id) {
		return R.ok(this.tenantQueryService.deletion(id));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('system:tenant:create')")
	public R<Long> create(@Validated @RequestBody TenantCreateCmd cmd) {
		return R.ok(this.tenantCommandService.create(cmd));
	}

	@PutMapping
	@PreAuthorize("hasAuthority('system:tenant:update')")
	public R<Void> update(@Validated @RequestBody TenantUpdateCmd cmd) {
		this.tenantCommandService.update(cmd);
		return R.ok();
	}

	@PutMapping("/{id}/status")
	@PreAuthorize("hasAuthority('system:tenant:update')")
	public R<Void> changeStatus(@PathVariable("id") long id, @Validated @RequestBody TenantStatusCmd cmd) {
		// 路径上的 id 是唯一事实源：请求体里的 id 被覆盖，避免"路径改 A、身体改 B"的越权
		cmd.setId(id);
		this.tenantCommandService.changeStatus(cmd);
		return R.ok();
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:tenant:delete')")
	public R<Void> delete(@PathVariable("id") long id,
			@RequestParam(value = "expectedRevision", required = false) @Nullable String expectedRevision) {
		this.tenantCommandService.delete(id, expectedRevision);
		return R.ok();
	}
}
