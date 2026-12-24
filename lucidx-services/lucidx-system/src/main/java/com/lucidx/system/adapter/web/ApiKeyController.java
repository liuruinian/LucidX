package com.lucidx.system.adapter.web;

import java.util.List;

import jakarta.validation.Valid;

import com.lucidx.common.core.R;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.ApiKeyAuthorizeCmd;
import com.lucidx.system.app.dto.ApiKeyBindCmd;
import com.lucidx.system.app.dto.ApiKeyCreateCmd;
import com.lucidx.system.app.dto.ApiKeyDebugRequestCmd;
import com.lucidx.system.app.dto.ApiKeyPageQuery;
import com.lucidx.system.app.dto.ApiKeySecretMaintenanceCmd;
import com.lucidx.system.app.dto.ApiKeyStatusCmd;
import com.lucidx.system.app.dto.ApiKeyUpdateCmd;
import com.lucidx.system.app.dto.OpenApiRouteCreateCmd;
import com.lucidx.system.app.dto.OpenApiRoutePageQuery;
import com.lucidx.system.app.dto.OpenApiRouteSyncCmd;
import com.lucidx.system.app.dto.OpenApiRouteUpdateCmd;
import com.lucidx.system.app.service.ApiKeyCommandService;
import com.lucidx.system.app.service.ApiKeyDebugService;
import com.lucidx.system.app.service.ApiKeyQueryService;
import com.lucidx.system.app.service.ApiKeySecretMaintenanceService;
import com.lucidx.system.app.service.OpenApiRouteService;
import com.lucidx.system.app.vo.ApiKeyAuthorizationVO;
import com.lucidx.system.app.vo.ApiKeyCredentialVO;
import com.lucidx.system.app.vo.ApiKeySecretMaintenanceVO;
import com.lucidx.system.app.vo.ApiKeySecretVO;
import com.lucidx.system.app.vo.ApiKeySyncResultVO;
import com.lucidx.system.app.vo.ApiKeyVO;
import com.lucidx.system.app.vo.BindUserVO;
import com.lucidx.system.app.vo.GatewayDebugVO;
import com.lucidx.system.app.vo.OpenApiRouteSyncResultVO;
import com.lucidx.system.app.vo.OpenApiRouteVO;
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
 * API-Key 与 OpenAPI 路由管理接口。
 */
@RestController
@RequestMapping("/system/apikey")
@Validated
public class ApiKeyController {

	private final ApiKeyCommandService commandService;
	private final ApiKeyQueryService queryService;
	private final OpenApiRouteService routeService;
	private final ApiKeyDebugService debugService;

	private final ApiKeySecretMaintenanceService secretMaintenance;

	public ApiKeyController(ApiKeyCommandService commandService, ApiKeyQueryService queryService,
			OpenApiRouteService routeService, ApiKeyDebugService debugService,
			ApiKeySecretMaintenanceService secretMaintenance) {
		this.commandService = commandService;
		this.queryService = queryService;
		this.routeService = routeService;
		this.debugService = debugService;
		this.secretMaintenance = secretMaintenance;
	}

	@GetMapping("/page")
	@PreAuthorize("hasAuthority('system:apikey:list')")
	public R<PageResult<ApiKeyVO>> page(@Valid ApiKeyPageQuery query) {
		return R.ok(this.queryService.page(query));
	}

	@GetMapping("/users")
	@PreAuthorize("hasAuthority('system:apikey:list')")
	public R<List<BindUserVO>> bindableUsers(@RequestParam(value = "keyword", required = false) String keyword) {
		return R.ok(this.queryService.bindableUsers(keyword));
	}

	@GetMapping("/{id}")
	@PreAuthorize("hasAuthority('system:apikey:list')")
	public R<ApiKeyVO> detail(@PathVariable("id") long id) {
		return R.ok(this.queryService.detail(id));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('system:apikey:create')")
	public R<ApiKeySecretVO> create(@Validated @RequestBody ApiKeyCreateCmd cmd) {
		return R.ok(this.commandService.create(cmd));
	}

	@PutMapping
	@PreAuthorize("hasAuthority('system:apikey:update')")
	public R<Void> update(@Validated @RequestBody ApiKeyUpdateCmd cmd) {
		this.commandService.update(cmd);
		return R.ok();
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('system:apikey:delete')")
	public R<Void> delete(@PathVariable("id") long id,
			@RequestParam(value = "expectedVersion", required = false) @Nullable Long expectedVersion) {
		if (expectedVersion == null) {
			this.commandService.delete(id);
		}
		else {
			this.commandService.delete(id, expectedVersion);
		}
		return R.ok();
	}

	@GetMapping("/{id}/credential")
	@PreAuthorize("hasAuthority('system:apikey:list')")
	public R<ApiKeyCredentialVO> credential(@PathVariable("id") long id) {
		return R.ok(this.queryService.credential(id));
	}

	@PostMapping("/{id}/rotate-secret")
	@PreAuthorize("hasAuthority('system:apikey:update')")
	public R<ApiKeySecretVO> rotateSecret(@PathVariable("id") long id,
			@RequestParam(value = "expectedVersion", required = false) @Nullable Long expectedVersion) {
		return R.ok(expectedVersion == null ? this.commandService.rotateSecret(id)
			: this.commandService.rotateSecret(id, expectedVersion));
	}

	@PutMapping("/{id}/bind")
	@PreAuthorize("hasAuthority('system:apikey:update')")
	public R<Void> bind(@PathVariable("id") long id, @Validated @RequestBody ApiKeyBindCmd cmd) {
		this.commandService.bind(id, cmd);
		return R.ok();
	}

	@PutMapping("/{id}/unbind")
	@PreAuthorize("hasAuthority('system:apikey:update')")
	public R<Void> unbind(@PathVariable("id") long id) {
		this.commandService.unbind(id);
		return R.ok();
	}

	@PutMapping("/{id}/status")
	@PreAuthorize("hasAuthority('system:apikey:update')")
	public R<Void> changeStatus(@PathVariable("id") long id, @Validated @RequestBody ApiKeyStatusCmd cmd) {
		this.commandService.changeStatus(id, cmd);
		return R.ok();
	}

	@GetMapping("/{id}/routes")
	@PreAuthorize("hasAuthority('system:apikey:list')")
	public R<ApiKeyAuthorizationVO> authorization(@PathVariable("id") long id) {
		return R.ok(this.queryService.authorization(id));
	}

	@PutMapping("/{id}/routes")
	@PreAuthorize("hasAuthority('system:apikey:authorize')")
	public R<ApiKeySyncResultVO> saveRoutes(@PathVariable("id") long id,
			@RequestBody ApiKeyAuthorizeCmd cmd) {
		return R.ok(this.commandService.saveRoutes(id, cmd));
	}

	@PostMapping("/{id}/sync")
	@PreAuthorize("hasAuthority('system:apikey:sync')")
	public R<ApiKeySyncResultVO> sync(@PathVariable("id") long id) {
		return R.ok(this.commandService.sync(id));
	}

	@GetMapping("/routes/page")
	@PreAuthorize("hasAuthority('system:apikey:list')")
	public R<PageResult<OpenApiRouteVO>> routePage(@Valid OpenApiRoutePageQuery query) {
		return R.ok(this.routeService.page(query));
	}

	@PostMapping("/routes")
	@PreAuthorize("hasAuthority('system:apikey:create')")
	public R<Long> createRoute(@Validated @RequestBody OpenApiRouteCreateCmd cmd) {
		return R.ok(this.routeService.create(cmd));
	}

	@PutMapping("/routes")
	@PreAuthorize("hasAuthority('system:apikey:update')")
	public R<Void> updateRoute(@Validated @RequestBody OpenApiRouteUpdateCmd cmd) {
		this.routeService.update(cmd);
		return R.ok();
	}

	@DeleteMapping("/routes/{id}")
	@PreAuthorize("hasAuthority('system:apikey:delete')")
	public R<Void> deleteRoute(@PathVariable("id") long id,
			@RequestParam(value = "expectedVersion", required = false) @Nullable Long expectedVersion) {
		if (expectedVersion == null) {
			this.routeService.delete(id);
		}
		else {
			this.routeService.delete(id, expectedVersion);
		}
		return R.ok();
	}

	@PostMapping("/routes/sync")
	@PreAuthorize("hasAuthority('system:apikey:sync')")
	public R<OpenApiRouteSyncResultVO> syncRoutes(@RequestBody OpenApiRouteSyncCmd cmd) {
		return R.ok(this.routeService.sync(cmd));
	}

	@PostMapping("/debug/request")
	@PreAuthorize("hasAuthority('system:apikey:debug')")
	public R<GatewayDebugVO> debugRequest(@Validated @RequestBody ApiKeyDebugRequestCmd cmd) {
		return R.ok(this.debugService.debug(cmd));
	}

	@PostMapping("/secret-maintenance/reencrypt")
	@PreAuthorize("hasAuthority('system:apikey:update')")
	public R<ApiKeySecretMaintenanceVO> reencryptSecrets(
			@Validated @RequestBody ApiKeySecretMaintenanceCmd cmd) {
		return R.ok(this.secretMaintenance.reencryptBatch(cmd.getLimit(), cmd.getAfterId()));
	}

	@PostMapping("/secret-maintenance/verify")
	@PreAuthorize("hasAuthority('system:apikey:update')")
	public R<ApiKeySecretMaintenanceVO> verifySecrets(
			@Validated @RequestBody ApiKeySecretMaintenanceCmd cmd) {
		return R.ok(this.secretMaintenance.verifyBatch(cmd.getLimit(), cmd.getAfterId()));
	}

	@PostMapping("/secret-maintenance/rollback")
	@PreAuthorize("hasAuthority('system:apikey:update')")
	public R<ApiKeySecretMaintenanceVO> rollbackSecrets(
			@Validated @RequestBody ApiKeySecretMaintenanceCmd cmd) {
		return R.ok(this.secretMaintenance.rollbackBatch(cmd.getLimit(), cmd.getAfterId()));
	}

	@PostMapping("/secret-maintenance/downgrade")
	@PreAuthorize("hasAuthority('system:apikey:update')")
	public R<ApiKeySecretMaintenanceVO> downgradeSecrets(
			@Validated @RequestBody ApiKeySecretMaintenanceCmd cmd) {
		return R.ok(this.secretMaintenance.downgradeBatch(cmd.getLimit(), cmd.getAfterId()));
	}
}
