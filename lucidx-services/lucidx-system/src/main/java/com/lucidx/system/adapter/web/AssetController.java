// lucidx-codegen:v1 system:asset
package com.lucidx.system.adapter.web;

import jakarta.validation.Valid;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.AssetPageQuery;
import com.lucidx.system.app.dto.AssetSaveCmd;
import com.lucidx.system.app.service.AssetCommandService;
import com.lucidx.system.app.service.AssetQueryService;
import com.lucidx.system.app.vo.AssetVO;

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

/**
 * 资产管理接口。
 *
 * <p>仅在 {@code lucidx.business.asset.enabled=true} 时启用；写操作受租户上下文约束，
 * 创建和更新受字段写权限约束。</p>
 */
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

	/**
	 * 分页查询资产，并按调用方权限投影敏感字段。
	 *
	 * <p>调用方需具备 {@code system:asset:list} 权限。</p>
	 */
	@GetMapping("/page")
	@PreAuthorize("hasAuthority('system:asset:list')")
	public R<PageResult<AssetVO>> page(@Valid AssetPageQuery query) {
		return R.ok(this.queries.page(query));
	}

	/**
	 * 查询资产详情。
	 *
	 * <p>调用方需具备 {@code system:asset:list} 权限；记录不存在时返回业务错误。</p>
	 */
	@GetMapping("/{id}")
	@PreAuthorize("hasAuthority('system:asset:list')")
	public R<AssetVO> detail(@PathVariable("id") long id) {
		return R.ok(this.queries.detail(id));
	}

	/**
	 * 创建资产并返回新 ID。
	 *
	 * <p>调用方需具备 {@code system:asset:create} 权限，提交字段受字段写权限限制。</p>
	 */
	@PostMapping
	@PreAuthorize("hasAuthority('system:asset:create')")
	public R<Long> create(@Valid @RequestBody AssetSaveCmd command) {
		return R.ok(this.commands.create(command));
	}

	/**
	 * 更新资产。
	 *
	 * <p>调用方需具备 {@code system:asset:update} 权限，仅更新已提交且可写的字段。</p>
	 */
	@PutMapping("/{id}")
	@PreAuthorize("hasAuthority('system:asset:update')")
	public R<Void> update(@PathVariable("id") long id, @Valid @RequestBody AssetSaveCmd command) {
		this.commands.update(id, command);
		return R.ok();
	}

	/**
	 * 删除资产。
	 *
	 * <p>调用方需具备 {@code system:asset:delete} 权限。</p>
	 */
	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:asset:delete')")
	public R<Void> delete(@PathVariable("id") long id) {
		this.commands.delete(id);
		return R.ok();
	}
}
