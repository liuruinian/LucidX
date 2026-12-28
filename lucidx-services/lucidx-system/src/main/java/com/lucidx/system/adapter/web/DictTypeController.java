package com.lucidx.system.adapter.web;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import com.lucidx.common.core.R;
import com.lucidx.system.app.dto.DictTypeCreateCmd;
import com.lucidx.system.app.dto.DictTypeUpdateCmd;
import com.lucidx.system.app.service.DictTypeCommandService;
import com.lucidx.system.app.service.DictTypeQueryService;
import com.lucidx.system.app.vo.DictTypeVO;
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

/**
 * 字典类型管理接口。
 *
 * <p>字典类型是全局数据；写操作由应用层限制为平台租户，读操作需具备相应权限并返回共享数据集。</p>
 */
@RestController
@RequestMapping("/system/dict/type")
@Validated
public class DictTypeController {

	private final DictTypeCommandService dictTypeCommandService;
	private final DictTypeQueryService dictTypeQueryService;

	public DictTypeController(DictTypeCommandService dictTypeCommandService,
			DictTypeQueryService dictTypeQueryService) {
		this.dictTypeCommandService = dictTypeCommandService;
		this.dictTypeQueryService = dictTypeQueryService;
	}

	/**
	 * 按关键字和状态查询字典类型，并附带字典项数量。
	 *
	 * <p>调用方需具备 {@code system:dict:list} 权限；关键字匹配编码和名称，
	 * 状态为空时不限制结果。</p>
	 */
	@GetMapping("/tree")
	@PreAuthorize("hasAuthority('system:dict:list')")
	public R<List<DictTypeVO>> tree(@RequestParam(value = "keyword", required = false) String keyword,
			@RequestParam(value = "status", required = false) String status, HttpServletRequest request) {
		return R.ok(this.dictTypeQueryService.tree(DictItemController.keyword(keyword, request), status));
	}

	/**
	 * 创建字典类型并返回新类型 ID。
	 *
	 * <p>调用方需具备 {@code system:dict:create} 权限；编码创建后不可修改。</p>
	 */
	@PostMapping
	@PreAuthorize("hasAuthority('system:dict:create')")
	public R<Long> create(@Validated @RequestBody DictTypeCreateCmd cmd) {
		return R.ok(this.dictTypeCommandService.create(cmd));
	}

	/**
	 * 更新字典类型名称、说明和可选状态。
	 *
	 * <p>调用方需具备 {@code system:dict:update} 权限；类型编码不可修改，
 * 状态为 {@code null} 表示保持不变；Web 入参不接受空白状态。</p>
	 */
	@PutMapping
	@PreAuthorize("hasAuthority('system:dict:update')")
	public R<Void> update(@Validated @RequestBody DictTypeUpdateCmd cmd) {
		this.dictTypeCommandService.update(cmd);
		return R.ok();
	}

	/**
	 * 删除字典类型。
	 *
	 * <p>调用方需具备 {@code system:dict:delete} 权限。存在字典项或类型为系统内置时拒绝删除；
	 * 传入 {@code expectedRevision} 时同时执行并发校验。{@code expectedRevision} 是不透明修订令牌，
	 * 调用方应原样回传 {@link DictTypeVO#getRevision()}；不匹配时返回冲突。
	 * 删除为物理删除，成功后类型编码可重新创建。</p>
	 *
	 * @param expectedRevision 可选的预期修订令牌；为 {@code null} 时不校验，空字符串会参与比较
	 */
	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:dict:delete')")
	public R<Void> delete(@PathVariable("id") long id,
			@RequestParam(value = "expectedRevision", required = false) @Nullable String expectedRevision) {
		this.dictTypeCommandService.delete(id, expectedRevision);
		return R.ok();
	}
}
