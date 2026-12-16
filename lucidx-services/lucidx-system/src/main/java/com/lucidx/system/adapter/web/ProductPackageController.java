package com.lucidx.system.adapter.web;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.ProductPackageCreateCmd;
import com.lucidx.system.app.dto.ProductPackageImpactCmd;
import com.lucidx.system.app.dto.ProductPackagePageQuery;
import com.lucidx.system.app.dto.ProductPackageUpdateCmd;
import com.lucidx.system.app.service.ProductPackageCommandService;
import com.lucidx.system.app.service.ProductPackageQueryService;
import com.lucidx.system.app.vo.ProductPackageImpactVO;
import com.lucidx.system.app.vo.ProductPackageOptionVO;
import com.lucidx.system.app.vo.ProductPackageVO;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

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
    public R<PageResult<ProductPackageVO>> page(@Valid ProductPackagePageQuery query) {
        return R.ok(productPackageQueryService.page(query));
    }

    @GetMapping("/options")
    @PreAuthorize("hasAuthority('system:tenant:assign-package')")
    public R<List<ProductPackageOptionVO>> options() {
        return R.ok(productPackageQueryService.options());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('system:package:list')")
    public R<ProductPackageVO> detail(@PathVariable("id") long id) {
        return R.ok(productPackageQueryService.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:package:create')")
    public R<Long> create(@Validated @RequestBody ProductPackageCreateCmd cmd) {
        return R.ok(productPackageCommandService.create(cmd));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:package:update')")
    public R<ProductPackageImpactVO> update(@Validated @RequestBody ProductPackageUpdateCmd cmd) {
        return R.ok(productPackageCommandService.update(cmd));
    }

    @PostMapping("/impact-preview")
    @PreAuthorize("hasAuthority('system:package:update')")
    public R<ProductPackageImpactVO> previewImpact(@Validated @RequestBody ProductPackageImpactCmd cmd) {
        return R.ok(productPackageQueryService.previewImpact(cmd));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:package:delete')")
    public R<Void> delete(@PathVariable("id") long id) {
        productPackageCommandService.delete(id);
        return R.ok();
    }
}
