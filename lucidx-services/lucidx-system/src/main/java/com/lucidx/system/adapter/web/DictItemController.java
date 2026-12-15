package com.lucidx.system.adapter.web;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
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
import jakarta.validation.Valid;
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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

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
    public R<PageResult<DictItemVO>> page(@Valid DictPageQuery query) {
        return R.ok(dictItemQueryService.page(query));
    }

    @GetMapping("/{typeCode}/items")
    @PreAuthorize("hasAuthority('system:dict:list')")
    public R<List<DictItemVO>> items(@PathVariable("typeCode") String typeCode) {
        return R.ok(dictItemQueryService.items(typeCode));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:dict:create')")
    public R<Long> create(@Validated @RequestBody DictItemCreateCmd cmd) {
        return R.ok(dictItemCommandService.create(cmd));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:dict:update')")
    public R<Void> update(@Validated @RequestBody DictItemUpdateCmd cmd) {
        dictItemCommandService.update(cmd);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:dict:delete')")
    public R<Void> delete(@PathVariable("id") long id) {
        dictItemCommandService.delete(id);
        return R.ok();
    }

    @PutMapping("/batch/status")
    @PreAuthorize("hasAuthority('system:dict:update')")
    public R<Void> changeStatus(@Validated @RequestBody DictBatchStatusCmd cmd) {
        dictItemCommandService.changeStatus(cmd.getIds(), cmd.getStatus());
        return R.ok();
    }

    @PostMapping("/batch/delete")
    @PreAuthorize("hasAuthority('system:dict:delete')")
    public R<Void> batchDelete(@Validated @RequestBody DictBatchDeleteCmd cmd) {
        dictItemCommandService.batchDelete(cmd.getIds());
        return R.ok();
    }

    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('system:dict:create') and hasAuthority('system:dict:update')")
    public R<DictImportResultVO> importCsv(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "upsert", defaultValue = "false") boolean upsert) {
        try {
            return R.ok(dictImportService.importCsv(file.getBytes(), upsert));
        } catch (IOException e) {
            throw new ServiceException(ErrorCode.PARAM_INVALID, "读取 CSV 文件失败");
        }
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('system:dict:list')")
    public ResponseEntity<byte[]> export(@RequestParam(value = "typeCode", required = false) String typeCode,
                                         @RequestParam(value = "keyword", required = false) String keyword,
                                         @RequestParam(value = "status", required = false) String status) {
        List<DictItemVO> rows = dictItemQueryService.listForExport(typeCode, keyword, status);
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
}
