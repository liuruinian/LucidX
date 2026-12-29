package com.lucidx.ai.adapter.web.supplier;

import java.util.List;

import com.lucidx.ai.app.service.SupplierCommandService;
import com.lucidx.ai.app.service.SupplierQueryService;
import com.lucidx.ai.app.service.SupplierResult;
import com.lucidx.common.core.R;
import com.lucidx.common.tenant.TenantContextHolder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/ai/supplier")
public class SupplierController {
	private final SupplierCommandService commandService;
	private final SupplierQueryService queryService;

	public SupplierController(SupplierCommandService commandService, SupplierQueryService queryService) {
		this.commandService = commandService;
		this.queryService = queryService;
	}

	@GetMapping
	@PreAuthorize("hasAuthority('ai:supplier:list')")
	public R<List<SupplierResult>> list() {
		return R.ok(this.queryService.list(TenantContextHolder.require().tenantId()));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('ai:supplier:create')")
	public R<SupplierResult> create(@Valid @RequestBody CreateSupplierRequest request) {
		SupplierResult supplier = this.commandService.create(TenantContextHolder.require().tenantId(), request.name(),
			request.baseUrl(), request.apiKey());
		return R.ok(supplier);
	}

	public record CreateSupplierRequest(
		@NotBlank @Size(max = 120) String name,
		@NotBlank @Size(max = 2048) String baseUrl,
		@NotBlank @Size(max = 4096) String apiKey
	) { }
}
