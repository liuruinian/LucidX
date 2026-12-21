package com.lucidx.workflow.app;

import java.util.List;

import com.lucidx.common.audit.Audited;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.permission.DataScopePolicy;
import com.lucidx.extension.ExtensionAccess;
import com.lucidx.workflow.domain.ApprovalPlan;
import com.lucidx.workflow.domain.ApprovalRuntime;
import com.lucidx.workflow.domain.WorkflowDesigns;

import org.springframework.transaction.annotation.Transactional;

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
		DataScopePolicy actor = this.access.creator("system:workflow:design");
		this.access.require("system:user:list");
		ApprovalPlan plan = command.toPlan();
		if (!this.designs.activeReviewers(plan.reviewers())) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "审批人不存在或不可用");
		}

		long id = IdGenerator.nextId();
		String definition = this.runtime.deploy(actor.tenantId(), id, plan);
		WorkflowDesigns.Design design = new WorkflowDesigns.Design(id, plan.name(), definition, plan.steps().size());
		this.designs.publish(design, actor.userId());
		return id;
	}

	@Audited(operation = LIST, targetType = "WORKFLOW_DESIGN", targetIndex = -1)
	public Workspace list() {
		DataScopePolicy actor = this.access.require(LIST);
		List<WorkflowService.Blueprint> published = this.designs.list().stream()
			.map(design -> new Blueprint(design.id(), design.name(), design.stepCount()))
			.toList();
		List<WorkflowService.Application> mine = this.runtime.mine(actor.tenantId(), actor.userId()).stream()
			.map(row -> new Application(row.id(), row.title(), row.state()))
			.toList();
		return new Workspace(published, mine);
	}

	@Audited(operation = LIST, targetType = "WORKFLOW_BPMN")
	public String bpmn(long id) {
		DataScopePolicy actor = this.access.require(LIST);
		return this.runtime.bpmn(actor.tenantId(), readable(id));
	}

	@Audited(operation = "system:workflow:start", targetType = "WORKFLOW_REQUEST", fromResult = true)
	public long start(long id, String title) {
		DataScopePolicy actor = this.access.creator("system:workflow:start");
		this.access.require(LIST);
		String definition = readable(id);
		if (!this.designs.canStart(id)) {
			throw new ServiceException(ErrorCode.NOT_FOUND);
		}
		long request = IdGenerator.nextId();
		this.runtime.start(actor.tenantId(), actor.userId(), definition, request, title);
		return request;
	}

	@Audited(operation = DECIDE, targetType = "WORKFLOW_INBOX", targetIndex = -1)
	public List<Task> tasks() {
		DataScopePolicy actor = this.access.require(DECIDE);
		return this.runtime.inbox(actor.tenantId(), actor.userId()).stream()
			.map(task -> new Task(task.id(), task.node(), task.title()))
			.toList();
	}

	@Audited(operation = DECIDE, targetType = "WORKFLOW_REQUEST", fromResult = true)
	public long decide(String task, boolean approve) {
		DataScopePolicy actor = this.access.require(DECIDE);
		return this.runtime.decide(actor.tenantId(), actor.userId(), task, approve);
	}

	private String readable(long id) {
		return this.designs.readable(id)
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
