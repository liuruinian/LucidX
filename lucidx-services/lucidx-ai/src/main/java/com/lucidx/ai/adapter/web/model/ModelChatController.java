package com.lucidx.ai.adapter.web.model;

import java.util.List;
import java.util.UUID;

import com.lucidx.ai.app.service.ModelChatService;
import com.lucidx.ai.app.service.ChatCompletionView;
import com.lucidx.ai.app.service.ChatMessageRequest;
import com.lucidx.common.core.R;
import com.lucidx.common.tenant.TenantContextHolder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/ai/model")
public class ModelChatController {
	private final ModelChatService chatService;

	public ModelChatController(ModelChatService chatService) {
		this.chatService = chatService;
	}

	@PostMapping("/{id}/chat")
	@PreAuthorize("hasAuthority('ai:model:chat')")
	public R<ChatCompletionView> chat(@PathVariable UUID id, @Valid @RequestBody ChatRequest request) {
		return R.ok(this.chatService.complete(TenantContextHolder.require().tenantId(), id, request.messages()));
	}

	public record ChatRequest(@NotEmpty @Size(max = 100) List<ChatMessageRequest> messages) { }
}
