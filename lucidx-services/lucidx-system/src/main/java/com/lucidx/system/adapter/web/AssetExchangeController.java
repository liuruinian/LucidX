package com.lucidx.system.adapter.web;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardOpenOption;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.lucidx.common.core.R;
import com.lucidx.common.io.SheetFormat;
import com.lucidx.system.app.service.AssetExchangeService;
import com.lucidx.system.app.service.AssetImportRejected;
import com.lucidx.system.app.vo.AssetImportReport;

@RestController
@RequestMapping("/system/asset")
@ConditionalOnProperty(name = "lucidx.business.asset.enabled", havingValue = "true")
public class AssetExchangeController {
    private final AssetExchangeService exchange;

    public AssetExchangeController(AssetExchangeService exchange) {
        this.exchange = exchange;
    }

    @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('system:asset:import') and hasAuthority('system:asset:create')")
    public R<AssetImportReport> importSheet(
        @RequestParam("format") SheetFormat format,
        @RequestParam("file") MultipartFile file
    ) throws IOException {
        try (var source = file.getInputStream()) {
            int count = exchange.importSheet(format, source);
            return R.ok(new AssetImportReport(count, List.of()));
        } catch (AssetImportRejected rejected) {
            return R.ok(new AssetImportReport(0, rejected.errors()));
        }
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('system:asset:export') and hasAuthority('system:asset:list')")
    public void exportSheet(@RequestParam("format") SheetFormat format, HttpServletResponse response) throws IOException {
        // 审计已持久化、全部页均授权后再提交响应。客户端提前断开也要释放临时文件。
        var path = Files.createTempFile("lucidx-assets-", ".part");
        try (var file = FileChannel.open(
            path,
            StandardOpenOption.READ,
            StandardOpenOption.WRITE,
            StandardOpenOption.DELETE_ON_CLOSE,
            LinkOption.NOFOLLOW_LINKS
        )) {
            exchange.exportSheet(format, Channels.newOutputStream(file));
            file.position(0);

            boolean csv = format == SheetFormat.CSV;
            String name = csv ? "assets.csv" : "assets.xlsx";
            response.setContentType(csv ? "text/csv;charset=UTF-8" : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + name);
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setContentLengthLong(file.size());
            Channels.newInputStream(file).transferTo(response.getOutputStream());
        } finally {
            Files.deleteIfExists(path);
        }
    }
}
