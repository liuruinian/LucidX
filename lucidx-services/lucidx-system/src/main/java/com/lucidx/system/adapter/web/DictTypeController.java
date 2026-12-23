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

	@GetMapping("/tree")
	@PreAuthorize("hasAuthority('system:dict:list')")
	public R<List<DictTypeVO>> tree(@RequestParam(value = "keyword", required = false) String keyword,
			@RequestParam(value = "status", required = false) String status, HttpServletRequest request) {
		return R.ok(this.dictTypeQueryService.tree(DictItemController.keyword(keyword, request), status));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('system:dict:create')")
	public R<Long> create(@Validated @RequestBody DictTypeCreateCmd cmd) {
		return R.ok(this.dictTypeCommandService.create(cmd));
	}

	@PutMapping
	@PreAuthorize("hasAuthority('system:dict:update')")
	public R<Void> update(@Validated @RequestBody DictTypeUpdateCmd cmd) {
		this.dictTypeCommandService.update(cmd);
		return R.ok();
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:dict:delete')")
	public R<Void> delete(@PathVariable("id") long id,
			@RequestParam(value = "expectedRevision", required = false) @Nullable String expectedRevision) {
		this.dictTypeCommandService.delete(id, expectedRevision);
		return R.ok();
	}
}
