package com.lucidx.system.adapter.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.R;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.web.filter.XssRequestWrapper;
import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.dto.UserPageQuery;
import com.lucidx.system.app.dto.UserPasswordCmd;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.dto.UserUpdateCmd;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.service.UserQueryService;
import com.lucidx.system.app.vo.UserPageVO;
import com.lucidx.system.app.vo.UserRolesVO;
import com.lucidx.system.app.vo.UserVO;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.WebUtils;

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
		return R.ok(this.fields.metadata(operation));
	}

	@GetMapping("/export")
	@PreAuthorize("hasAuthority('system:user:export')")
	public org.springframework.http.ResponseEntity<byte[]> export(
		HttpServletRequest request,
		@org.springframework.web.bind.annotation.RequestParam(value = "keyword", required = false) String keyword,
		@org.springframework.web.bind.annotation.RequestParam(value = "status", required = false) String status,
		@org.springframework.web.bind.annotation.RequestParam(value = "columns",
				required = false) java.util.List<String> columns) {
		return org.springframework.http.ResponseEntity.ok()
			.cacheControl(org.springframework.http.CacheControl.noStore())
			.header("Content-Disposition", "attachment; filename=users.csv")
			.contentType(new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
			.body(this.exports.export(lookupText(request, "keyword", keyword), status, columns));
	}

	@GetMapping("/page")
	@PreAuthorize("hasAuthority('system:user:list')")
	public R<UserPageVO> page(@Valid UserPageQuery query, HttpServletRequest request) {
		query.setKeyword(lookupText(request, "keyword", query.getKeyword()));
		return R.ok(this.userQueryService.managementPage(query));
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAuthority('system:user:list')")
	public R<UserVO> detail(@PathVariable("id") long id) {
		return R.ok(this.userQueryService.detail(id));
	}

	@GetMapping(value = "/{id}", params = "view=roles")
	@PreAuthorize("hasAuthority('system:user:list') and hasAuthority('system:role:list')")
	public R<UserRolesVO> roleBindings(@PathVariable("id") long id) {
		return R.ok(this.userQueryService.roleBindings(id));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('system:user:create')")
	public R<Long> create(@Validated @RequestBody UserCreateCmd cmd) {
		return R.ok(this.userCommandService.create(cmd));
	}

	@PutMapping
	@PreAuthorize("hasAuthority('system:user:update')")
	public R<Void> update(@Validated @RequestBody UserUpdateCmd cmd) {
		this.userCommandService.update(cmd);
		return R.ok();
	}

	@PutMapping("/{id}/password")
	@PreAuthorize("hasAuthority('system:user:reset-password')")
	public R<Void> resetPassword(@PathVariable("id") long id,
			@Validated @RequestBody UserPasswordCmd cmd) {
		this.userCommandService.resetPassword(id, cmd);
		return R.ok();
	}

	@PutMapping("/{id}/roles")
	@PreAuthorize("hasAuthority('system:user:update')")
	public R<Void> bindRoles(@PathVariable("id") long id, @Validated @RequestBody UserRoleCmd cmd) {
		this.userCommandService.bindRoles(id, cmd);
		return R.ok();
	}

	@GetMapping("/{id}/oidc-bindings")
	@PreAuthorize("hasAuthority('system:user:list')")
	public R<java.util.List<com.lucidx.system.app.vo.OidcBindingVO>> oidcBindings(@PathVariable("id") long id) {
		return R.ok(this.oidcBindings.list(id));
	}

	@PostMapping("/{id}/oidc-bindings")
	@PreAuthorize("hasAuthority('system:user:update')")
	public R<Void> bindOidc(@PathVariable("id") long id,
			@Validated @RequestBody com.lucidx.system.app.dto.OidcBindingCmd cmd) {
		this.oidcBindings.bind(id, cmd);
		return R.ok();
	}

	@DeleteMapping("/{id}/oidc-bindings")
	@PreAuthorize("hasAuthority('system:user:update')")
	public R<Void> unbindOidc(@PathVariable("id") long id, HttpServletRequest request,
			@org.springframework.web.bind.annotation.RequestParam("issuer") String issuer,
					@org.springframework.web.bind.annotation.RequestParam("subject") String subject) {
		this.oidcBindings.unbind(id, lookupText(request, "issuer", issuer), lookupText(request, "subject", subject));
		return R.ok();
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:user:delete')")
	public R<Void> delete(@PathVariable("id") long id) {
		this.userCommandService.delete(id);
		return R.ok();
	}

	/**
	 * JSON 写入的是原文，查询与解绑需匹配同一文本。仅还原当前请求包装器添加的一层 HTML 转义，
	 * 结果只作为查询绑定值，仍由用例校验身份并按输出上下文编码。
	 */
	private static @Nullable String lookupText(HttpServletRequest request, String name, @Nullable String value) {
		String[] values = request.getParameterValues(name);
		if (values != null && values.length > 1) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "查询参数不能重复");
		}
		if (value == null || WebUtils.getNativeRequest(request, XssRequestWrapper.class) == null) {
			return value;
		}
		return HtmlUtils.htmlUnescape(value);
	}
}
