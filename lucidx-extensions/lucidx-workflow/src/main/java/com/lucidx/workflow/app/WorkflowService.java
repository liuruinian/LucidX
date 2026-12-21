package com.lucidx.workflow.app;
import java.util.List;

import org.springframework.transaction.annotation.Transactional;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.extension.ExtensionAccess;
import com.lucidx.workflow.domain.ApprovalRuntime;
import com.lucidx.workflow.domain.WorkflowDesigns;

@Transactional
public class WorkflowService {
    private static final String LIST = "system:workflow:list";

    private static final String DECIDE = "system:workflow:decide";

    private final ExtensionAccess access;

    private final WorkflowDesigns designs;

    private final ApprovalRuntime runtime;

    public WorkflowService(ExtensionAccess access, WorkflowDesigns designs, ApprovalRuntime runtime) {
        this.access = access;
        this.designs = designs;
        this.runtime = runtime;
    }

    @Audited(operation = "system:workflow:design", targetType = "WORKFLOW_DESIGN", fromResult = true)
    public long publish(PublishWorkflow command) {
        var actor = access.creator("system:workflow:design");
        access.require("system:user:list");
        var plan = command.toPlan();
        if (!designs.activeReviewers(plan.reviewers())) {
            throw new ServiceException(ErrorCode.NOT_FOUND, "审批人不存在或不可用");
        }

        long id = IdGenerator.nextId();
        String definition = runtime.deploy(actor.tenantId(), id, plan);
        var design = new WorkflowDesigns.Design(id, plan.name(), definition, plan.steps().size());
        designs.publish(design, actor.userId());
        return id;
    }

    @Audited(operation = LIST, targetType = "WORKFLOW_DESIGN", targetIndex = -1)
    public Workspace list() {
        var actor = access.require(LIST);
        var published = designs.list().stream()
            .map(design -> new Blueprint(design.id(), design.name(), design.stepCount()))
            .toList();
        var mine = runtime.mine(actor.tenantId(), actor.userId()).stream()
            .map(row -> new Application(row.id(), row.title(), row.state()))
            .toList();
        return new Workspace(published, mine);
    }

    @Audited(operation = LIST, targetType = "WORKFLOW_BPMN")
    public String bpmn(long id) {
        var actor = access.require(LIST);
        return runtime.bpmn(actor.tenantId(), readable(id));
    }

    @Audited(operation = "system:workflow:start", targetType = "WORKFLOW_REQUEST", fromResult = true)
    public long start(long id, String title) {
        var actor = access.creator("system:workflow:start");
        access.require(LIST);
        String definition = readable(id);
        if (!designs.canStart(id)) {
            throw new ServiceException(ErrorCode.NOT_FOUND);
        }
        long request = IdGenerator.nextId();
        runtime.start(actor.tenantId(), actor.userId(), definition, request, title);
        return request;
    }

    @Audited(operation = DECIDE, targetType = "WORKFLOW_INBOX", targetIndex = -1)
    public List<Task> tasks() {
        var actor = access.require(DECIDE);
        return runtime.inbox(actor.tenantId(), actor.userId()).stream()
            .map(task -> new Task(task.id(), task.node(), task.title()))
            .toList();
    }

    @Audited(operation = DECIDE, targetType = "WORKFLOW_REQUEST", fromResult = true)
    public long decide(String task, boolean approve) {
        var actor = access.require(DECIDE);
        return runtime.decide(actor.tenantId(), actor.userId(), task, approve);
    }

    private String readable(long id) {
        return designs.readable(id)
            .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND));
    }

    public record Workspace(
        List<Blueprint> designs,
        List<Application> mine
    ) {
    }

    public record Blueprint(
        long id,
        String name,
        int stepCount
    ) {
    }

    public record Application(
        long id,
        String title,
        String state
    ) {
    }

    public record Task(
        String id,
        String node,
        String title
    ) {
    }
}
