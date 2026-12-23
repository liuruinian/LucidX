package com.lucidx.system.adapter.web;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.web.filter.XssRequestWrapper;
import com.lucidx.system.app.dto.ProductPackageCreateCmd;
import com.lucidx.system.app.dto.ProductPackageImpactCmd;
import com.lucidx.system.app.dto.ProductPackagePageQuery;
import com.lucidx.system.app.dto.ProductPackageUpdateCmd;
import com.lucidx.system.app.service.ProductPackageCommandService;
import com.lucidx.system.app.service.ProductPackageQueryService;
import com.lucidx.system.app.vo.PackageSubscriberVO;
import com.lucidx.system.app.vo.ProductPackageImpactVO;
import com.lucidx.system.app.vo.ProductPackageOptionVO;
import com.lucidx.system.app.vo.ProductPackageVO;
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
 * 产品包管理接口（平台专属）。
 */
@RestController
@RequestMapping("/system/package")
@Validated
public class ProductPackageController {

	private final ProductPackageCommandService productPackageCommandService;
	private final ProductPackageQueryService productPackageQueryService;

	public ProductPackageController(ProductPackageCommandService productPackageCommandService,
			ProductPackageQueryService productPackageQueryService) {
		this.productPackageCommandService = productPackageCommandService;
		this.productPackageQueryService = productPackageQueryService;
	}

	@GetMapping("/page")
	@PreAuthorize("hasAuthority('system:package:list')")
	public R<PageResult<ProductPackageVO>> page(@Valid ProductPackagePageQuery query, HttpServletRequest request) {
		lookup(query, request);
		return R.ok(this.productPackageQueryService.page(query));
	}

	@GetMapping(value = "/{id}", params = "view=tenants")
	@PreAuthorize("hasAuthority('system:package:list') and hasAuthority('system:tenant:list')")
	public R<PageResult<PackageSubscriberVO>> subscribers(@PathVariable("id") long id,
			@Valid ProductPackagePageQuery query, HttpServletRequest request) {
		lookup(query, request);
		return R.ok(this.productPackageQueryService.subscribers(id, query));
	}

	@GetMapping("/options")
	@PreAuthorize("hasAuthority('system:tenant:assign-package')")
	public R<List<ProductPackageOptionVO>> options() {
		return R.ok(this.productPackageQueryService.options());
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAuthority('system:package:list')")
	public R<ProductPackageVO> detail(@PathVariable("id") long id) {
		return R.ok(this.productPackageQueryService.detail(id));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('system:package:create')")
	public R<Long> create(@Validated @RequestBody ProductPackageCreateCmd cmd) {
		return R.ok(this.productPackageCommandService.create(cmd));
	}

	@PutMapping
	@PreAuthorize("hasAuthority('system:package:update')")
	public R<ProductPackageImpactVO> update(@Validated @RequestBody ProductPackageUpdateCmd cmd) {
		return R.ok(this.productPackageCommandService.update(cmd));
	}

	@PostMapping("/impact-preview")
	@PreAuthorize("hasAuthority('system:package:update')")
	public R<ProductPackageImpactVO> previewImpact(@Validated @RequestBody ProductPackageImpactCmd cmd) {
		return R.ok(this.productPackageQueryService.previewImpact(cmd));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:package:delete')")
	public R<Void> delete(@PathVariable("id") long id,
			@RequestParam(value = "expectedRevision", required = false) @Nullable String expectedRevision) {
		this.productPackageCommandService.delete(id, expectedRevision);
		return R.ok();
	}

	private static void lookup(ProductPackagePageQuery query, HttpServletRequest request) {
		// 仅将当前请求包装器加的一层转义还原为检索值，保留正文和输出保护。
		if (query.getKeyword() != null && WebUtils.getNativeRequest(request, XssRequestWrapper.class) != null) {
			query.setKeyword(HtmlUtils.htmlUnescape(query.getKeyword()));
		}
	}
}
