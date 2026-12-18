package com.lucidx.system.adapter.web;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.*;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.service.UserQueryService;
import com.lucidx.system.app.vo.UserVO;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * 用户管理接口（当前租户内）。
 *
 * <p>租户来自 JWT，不接受任何"租户 ID"参数：一旦允许前端传，跨租户写入只差一个改包工具。</p>
 */
@RestController
@RequestMapping("/system/user")
@Validated
public class UserController {

    private final UserCommandService userCommandService;
    private final UserQueryService userQueryService;
    private final com.lucidx.system.app.service.UserFieldService fields;
    private final com.lucidx.system.app.service.UserExportService exports;
    private final com.lucidx.system.app.service.OidcBindingService oidcBindings;

    public UserController(UserCommandService userCommandService, UserQueryService userQueryService,
                          com.lucidx.system.app.service.UserFieldService fields,
                          com.lucidx.system.app.service.UserExportService exports,
                          com.lucidx.system.app.service.OidcBindingService oidcBindings) {
        this.fields = fields;
        this.exports = exports;
        this.oidcBindings = oidcBindings;
        this.userCommandService = userCommandService;
        this.userQueryService = userQueryService;
    }

    @GetMapping("/field-policy")
    @PreAuthorize("hasAuthority('system:user:list')")
    public R<java.util.Map<String, com.lucidx.common.permission.FieldAccess>> fieldPolicy(
        @org.springframework.web.bind.annotation.RequestParam("operation") String operation) {
        return R.ok(fields.metadata(operation));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('system:user:export')")
    public org.springframework.http.ResponseEntity<byte[]> export(
        @org.springframework.web.bind.annotation.RequestParam(value = "keyword", required = false) String keyword,
        @org.springframework.web.bind.annotation.RequestParam(value = "status", required = false) String status,
        @org.springframework.web.bind.annotation.RequestParam(value = "columns", required = false) java.util.List<String> columns) {
        return org.springframework.http.ResponseEntity.ok()
            .cacheControl(org.springframework.http.CacheControl.noStore())
            .header("Content-Disposition", "attachment; filename=users.csv")
            .contentType(new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
            .body(exports.export(keyword, status, columns));
    }

    @GetMapping("/page")
    @PreAuthorize("hasAuthority('system:user:list')")
    public R<PageResult<UserVO>> page(@Valid UserPageQuery query) {
        return R.ok(userQueryService.page(query));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('system:user:list')")
    public R<UserVO> detail(@PathVariable("id") long id) {
        return R.ok(userQueryService.detail(id));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:user:create')")
    public R<Long> create(@Validated @RequestBody UserCreateCmd cmd) {
        return R.ok(userCommandService.create(cmd));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('system:user:update')")
    public R<Void> update(@Validated @RequestBody UserUpdateCmd cmd) {
        userCommandService.update(cmd);
        return R.ok();
    }

    @PutMapping("/{id}/password")
    @PreAuthorize("hasAuthority('system:user:reset-password')")
    public R<Void> resetPassword(@PathVariable("id") long id,
                                 @Validated @RequestBody UserPasswordCmd cmd) {
        userCommandService.resetPassword(id, cmd);
        return R.ok();
    }

    @PutMapping("/{id}/roles")
    @PreAuthorize("hasAuthority('system:user:update')")
    public R<Void> bindRoles(@PathVariable("id") long id, @Validated @RequestBody UserRoleCmd cmd) {
        userCommandService.bindRoles(id, cmd);
        return R.ok();
    }

    @GetMapping("/{id}/oidc-bindings")
    @PreAuthorize("hasAuthority('system:user:list')")
    public R<java.util.List<com.lucidx.system.app.vo.OidcBindingVO>> oidcBindings(@PathVariable("id") long id) {
        return R.ok(oidcBindings.list(id));
    }

    @PostMapping("/{id}/oidc-bindings")
    @PreAuthorize("hasAuthority('system:user:update')")
    public R<Void> bindOidc(@PathVariable("id") long id,
                            @Validated @RequestBody com.lucidx.system.app.dto.OidcBindingCmd cmd) {
        oidcBindings.bind(id, cmd);
        return R.ok();
    }

    @DeleteMapping("/{id}/oidc-bindings")
    @PreAuthorize("hasAuthority('system:user:update')")
    public R<Void> unbindOidc(@PathVariable("id") long id,
                              @org.springframework.web.bind.annotation.RequestParam("issuer") String issuer,
                              @org.springframework.web.bind.annotation.RequestParam("subject") String subject) {
        oidcBindings.unbind(id, issuer, subject);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('system:user:delete')")
    public R<Void> delete(@PathVariable("id") long id) {
        userCommandService.delete(id);
        return R.ok();
    }
}
