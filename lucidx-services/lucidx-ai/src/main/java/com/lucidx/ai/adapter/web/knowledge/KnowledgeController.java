package com.lucidx.ai.adapter.web.knowledge;

import java.util.List;
import java.util.UUID;

import com.lucidx.ai.app.service.KnowledgeBaseResult;
import com.lucidx.ai.app.service.KnowledgeCommandService;
import com.lucidx.ai.app.service.KnowledgeQueryService;
import com.lucidx.ai.app.service.KnowledgeSearchResult;
import com.lucidx.common.core.R;
import com.lucidx.common.tenant.TenantContextHolder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/ai/knowledge-base")
public class KnowledgeController {
	private final KnowledgeCommandService commandService;
	private final KnowledgeQueryService queryService;

	public KnowledgeController(KnowledgeCommandService commandService, KnowledgeQueryService queryService) {
		this.commandService = commandService;
		this.queryService = queryService;
	}

	@GetMapping
	@PreAuthorize("hasAuthority('ai:knowledge:list')")
	public R<List<KnowledgeBaseResult>> list() {
		return R.ok(this.queryService.listBases(TenantContextHolder.require().tenantId()));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('ai:knowledge:create')")
	public R<KnowledgeBaseResult> create(@Valid @RequestBody CreateBaseRequest request) {
		return R.ok(this.commandService.createBase(TenantContextHolder.require().tenantId(), request.name()));
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasAuthority('ai:knowledge:update')")
	public R<KnowledgeBaseResult> update(@PathVariable UUID id, @Valid @RequestBody CreateBaseRequest request) {
		return R.ok(this.commandService.updateBase(TenantContextHolder.require().tenantId(), id, request.name()));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('ai:knowledge:delete')")
	public R<Void> delete(@PathVariable UUID id) {
		this.commandService.deleteBase(TenantContextHolder.require().tenantId(), id);
		return R.ok();
	}

	@PostMapping("/{id}/documents")
	@PreAuthorize("hasAuthority('ai:knowledge:upload')")
	public R<UUID> ingest(@PathVariable UUID id, @Valid @RequestBody IngestTextRequest request) {
		return R.ok(this.commandService.ingestText(TenantContextHolder.require().tenantId(), id,
			request.fileName(), request.contentType(), request.content()));
	}

	@GetMapping("/{id}/search")
	@PreAuthorize("hasAuthority('ai:knowledge:list')")
	public R<List<KnowledgeSearchResult>> search(@PathVariable UUID id, @RequestParam String q,
		@RequestParam(defaultValue = "10") int limit) {
		return R.ok(this.queryService.search(TenantContextHolder.require().tenantId(), id, q, limit));
	}

	public record CreateBaseRequest(@NotBlank @Size(max = 120) String name) { }

	public record IngestTextRequest(
		@NotBlank @Size(max = 512) String fileName,
		@NotNull String contentType,
		@NotBlank @Size(max = 4_194_304) String content
	) { }
}
