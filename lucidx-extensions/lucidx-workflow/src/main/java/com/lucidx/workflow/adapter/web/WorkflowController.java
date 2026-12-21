package com.lucidx.workflow.adapter.web;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.lucidx.common.core.R;
import com.lucidx.workflow.app.PublishWorkflow;
import com.lucidx.workflow.app.WorkflowService;

@RestController
@RequestMapping("/system/workflow")
public class WorkflowController {
    private final WorkflowService workflows;

    public WorkflowController(WorkflowService workflows) {
        this.workflows = workflows;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('system:workflow:list')")
    public R<WorkflowService.Workspace> list() {
        return R.ok(workflows.list());
    }

    @PostMapping
    @PreAuthorize("hasAuthority('system:workflow:design') and hasAuthority('system:user:list')")
    public R<Long> publish(@Valid @RequestBody PublishWorkflow command) {
        return R.ok(workflows.publish(command));
    }

    @GetMapping("/{id}/bpmn")
    @PreAuthorize("hasAuthority('system:workflow:list')")
    public R<String> bpmn(@PathVariable long id) {
        return R.ok(workflows.bpmn(id));
    }

    @PostMapping("/{id}/start")
    @PreAuthorize("hasAuthority('system:workflow:start') and hasAuthority('system:workflow:list')")
    public R<Long> start(@PathVariable long id, @Valid @RequestBody Start request) {
        return R.ok(workflows.start(id, request.title()));
    }

    @GetMapping("/tasks")
    @PreAuthorize("hasAuthority('system:workflow:decide')")
    public R<List<WorkflowService.Task>> tasks() {
        return R.ok(workflows.tasks());
    }

    @PostMapping("/tasks/{id:[a-zA-Z0-9-]{1,64}}")
    @PreAuthorize("hasAuthority('system:workflow:decide')")
    public R<Long> decide(@PathVariable String id, @Valid @RequestBody Decision decision) {
        return R.ok(workflows.decide(id, decision.approve()));
    }

    public record Start(
        @NotBlank @Size(max = 60) String title
    ) {
    }

    public record Decision(
        @NotNull Boolean approve
    ) {
    }
}
