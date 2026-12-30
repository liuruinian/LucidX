package com.lucidx.ai.adapter.web.agent;

import java.util.List;
import java.util.UUID;

import com.lucidx.ai.app.service.AgentCommandService;
import com.lucidx.ai.app.service.AgentQueryService;
import com.lucidx.ai.app.service.AgentResult;
import com.lucidx.common.core.R;
import com.lucidx.common.tenant.TenantContextHolder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/ai/agent")
public class AgentController {
	private final AgentCommandService commandService;
	private final AgentQueryService queryService;

	public AgentController(AgentCommandService commandService, AgentQueryService queryService) {
		this.commandService = commandService;
		this.queryService = queryService;
	}

	@GetMapping
	@PreAuthorize("hasAuthority('ai:agent:list')")
	public R<List<AgentResult>> list() {
		return R.ok(this.queryService.list(TenantContextHolder.require().tenantId()));
	}

	@PostMapping
	@PreAuthorize("hasAuthority('ai:agent:create')")
	public R<AgentResult> create(@Valid @RequestBody CreateAgentRequest request) {
		return R.ok(this.commandService.create(TenantContextHolder.require().tenantId(), request.name(),
			request.slug(), request.systemPrompt(), request.memoryEnabled()));
	}

	@PutMapping("/{id}")
	@PreAuthorize("hasAuthority('ai:agent:update')")
	public R<AgentResult> update(@PathVariable UUID id, @Valid @RequestBody CreateAgentRequest request) {
		return R.ok(this.commandService.update(TenantContextHolder.require().tenantId(), id, request.name(),
			request.slug(), request.systemPrompt(), request.memoryEnabled()));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("hasAuthority('ai:agent:delete')")
	public R<Void> delete(@PathVariable UUID id) {
		this.commandService.delete(TenantContextHolder.require().tenantId(), id);
		return R.ok();
	}

	@PostMapping("/{id}/publish")
	@PreAuthorize("hasAuthority('ai:agent:publish')")
	public R<AgentResult> publish(@PathVariable UUID id) {
		return R.ok(this.commandService.publish(TenantContextHolder.require().tenantId(), id));
	}

	public record CreateAgentRequest(
		@NotBlank @Size(max = 120) String name,
		@NotBlank @Size(max = 120) String slug,
		@NotBlank @Size(max = 32_000) String systemPrompt,
		boolean memoryEnabled
	) { }
}
