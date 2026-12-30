package com.lucidx.ai.adapter.web.model;

import java.util.List;
import java.util.UUID;

import com.lucidx.ai.app.service.ModelCommandService;
import com.lucidx.ai.app.service.ModelQueryService;
import com.lucidx.ai.app.service.ModelResult;
import com.lucidx.common.core.R;
import com.lucidx.common.tenant.TenantContextHolder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/ai/model")
public class ModelController {
	private final ModelCommandService commandService;
	private final ModelQueryService queryService;

	public ModelController(ModelCommandService commandService, ModelQueryService queryService) {
		this.commandService = commandService;
		this.queryService = queryService;
	}

	@GetMapping
	@PreAuthorize("hasAuthority('ai:model:list')")
	public R<List<ModelResult>> list() {
		return R.ok(this.queryService.list(TenantContextHolder.require().tenantId()));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('ai:model:create')")
	public R<ModelResult> create(@Valid @RequestBody CreateModelRequest request) {
		return R.ok(this.commandService.create(TenantContextHolder.require().tenantId(), request.supplierId(),
			request.modelName(), request.modelType(), request.contextWindow()));
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasAuthority('ai:model:update')")
	public R<ModelResult> update(@PathVariable UUID id, @Valid @RequestBody CreateModelRequest request) {
		return R.ok(this.commandService.update(TenantContextHolder.require().tenantId(), id, request.supplierId(),
			request.modelName(), request.modelType(), request.contextWindow()));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('ai:model:delete')")
	public R<Void> delete(@PathVariable UUID id) {
		this.commandService.delete(TenantContextHolder.require().tenantId(), id);
		return R.ok();
	}

	public record CreateModelRequest(
		@NotNull UUID supplierId,
		@NotBlank @Size(max = 255) String modelName,
		@NotBlank String modelType,
		Integer contextWindow
	) { }
}
