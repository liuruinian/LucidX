package com.lucidx.system.adapter.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.web.filter.XssRequestWrapper;
import com.lucidx.system.app.dto.DictBatchDeleteCmd;
import com.lucidx.system.app.dto.DictBatchStatusCmd;
import com.lucidx.system.app.dto.DictItemCreateCmd;
import com.lucidx.system.app.dto.DictItemUpdateCmd;
import com.lucidx.system.app.dto.DictPageQuery;
import com.lucidx.system.app.service.DictImportService;
import com.lucidx.system.app.service.DictItemCommandService;
import com.lucidx.system.app.service.DictItemQueryService;
import com.lucidx.system.app.service.support.DictCsvCodec;
import com.lucidx.system.app.vo.DictImportResultVO;
import com.lucidx.system.app.vo.DictItemVO;
import org.jspecify.annotations.Nullable;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.WebUtils;

/**
 * 字典项管理接口。
 */
@RestController
@RequestMapping("/system/dict")
@Validated
public class DictItemController {

	private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

	private final DictItemCommandService dictItemCommandService;
	private final DictItemQueryService dictItemQueryService;
	private final DictImportService dictImportService;

	public DictItemController(DictItemCommandService dictItemCommandService,
			DictItemQueryService dictItemQueryService,
			DictImportService dictImportService) {
		this.dictItemCommandService = dictItemCommandService;
		this.dictItemQueryService = dictItemQueryService;
		this.dictImportService = dictImportService;
	}

	@GetMapping("/page")
	@PreAuthorize("hasAuthority('system:dict:list')")
	public R<PageResult<DictItemVO>> page(@Valid DictPageQuery query, HttpServletRequest request) {
		query.setKeyword(keyword(query.getKeyword(), request));
		return R.ok(this.dictItemQueryService.page(query));
	}

	@GetMapping("/{typeCode}/items")
	@PreAuthorize("hasAuthority('system:dict:list')")
	public R<List<DictItemVO>> items(@PathVariable("typeCode") String typeCode) {
		return R.ok(this.dictItemQueryService.items(typeCode));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('system:dict:create')")
	public R<Long> create(@Validated @RequestBody DictItemCreateCmd cmd) {
		return R.ok(this.dictItemCommandService.create(cmd));
	}

	@PutMapping
	@PreAuthorize("hasAuthority('system:dict:update')")
	public R<Void> update(@Validated @RequestBody DictItemUpdateCmd cmd) {
		this.dictItemCommandService.update(cmd);
		return R.ok();
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:dict:delete')")
	public R<Void> delete(@PathVariable("id") long id,
			@RequestParam(value = "expectedRevision", required = false) @Nullable String expectedRevision) {
		this.dictItemCommandService.delete(id, expectedRevision);
		return R.ok();
	}

	@PutMapping("/batch/status")
	@PreAuthorize("hasAuthority('system:dict:update')")
	public R<Void> changeStatus(@Validated @RequestBody DictBatchStatusCmd cmd) {
		this.dictItemCommandService.changeStatus(cmd);
		return R.ok();
	}

	@PostMapping("/batch/delete")
	@PreAuthorize("hasAuthority('system:dict:delete')")
	public R<Void> batchDelete(@Validated @RequestBody DictBatchDeleteCmd cmd) {
		this.dictItemCommandService.batchDelete(cmd);
		return R.ok();
	}

	@PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize("hasAuthority('system:dict:create') and hasAuthority('system:dict:update')")
	public R<DictImportResultVO> importCsv(
			@RequestPart("file") MultipartFile file,
			@RequestParam(value = "upsert", defaultValue = "false") boolean upsert,
			@RequestParam(value = "typeCode", required = false) @Nullable String typeCode) {
		String name = file.getOriginalFilename();
		if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".csv")
				|| file.isEmpty() || file.getSize() > DictCsvCodec.MAX_BYTES) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "请选择非空 CSV 文件，最大 1 MiB");
		}
		try {
			return R.ok(this.dictImportService.importCsv(file.getBytes(), upsert, typeCode));
		}
		catch (IOException failure) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "读取 CSV 文件失败", failure);
		}
	}

	@GetMapping("/export")
	@PreAuthorize("hasAuthority('system:dict:list')")
	public ResponseEntity<byte[]> export(@Valid DictPageQuery query, HttpServletRequest request,
			@RequestParam(value = "ids", required = false) @Nullable List<Long> ids) {
		query.setKeyword(keyword(query.getKeyword(), request));
		String typeCode = query.getTypeCode();
		List<DictItemVO> rows = this.dictItemQueryService.listForExport(query, ids);
		List<String[]> values = rows.stream()
			.map(row -> new String[]{row.getTypeCode(), row.getLabel(), row.getValue(),
				String.valueOf(row.getSortNo()), row.getStatus(), row.getRemark() == null ? "" : row.getRemark()})
			.toList();
		byte[] content = DictCsvCodec.render(values);
		String filename = "dict-" + (typeCode == null || typeCode.isBlank() ? "all" : typeCode)
			+ "-" + LocalDateTime.now().format(FILE_TIME) + ".csv";
		return ResponseEntity.ok()
			.contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
			.header(HttpHeaders.CONTENT_DISPOSITION,
				ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build().toString())
			.body(content);
	}

	static @Nullable String keyword(@Nullable String value, HttpServletRequest request) {
		return value != null && WebUtils.getNativeRequest(request, XssRequestWrapper.class) != null
				? HtmlUtils.htmlUnescape(value) : value;
	}
}
