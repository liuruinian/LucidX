package com.lucidx.workflow.infrastructure;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.workflow.domain.ApprovalPlan;
import com.lucidx.workflow.domain.ApprovalRuntime;
import org.flowable.bpmn.converter.BpmnXMLConverter;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.UserTask;
import org.flowable.common.engine.api.FlowableObjectNotFoundException;
import org.flowable.common.engine.api.FlowableOptimisticLockingException;
import org.flowable.common.engine.impl.identity.Authentication;
import org.flowable.engine.ProcessEngine;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;

/** Flowable 不检查调用主体。所有按 ID 执行的引擎命令都须先经租户和主体查询。 */
public final class ApprovalEngine implements ApprovalRuntime {
	private static final int PAGE_SIZE = 100;

	private final ProcessEngine engine;

	public ApprovalEngine(ProcessEngine engine) {
		this.engine = engine;
	}

	@Override
	public String deploy(long tenant, long design, ApprovalPlan plan) {
		String key = "approval" + design;
		BpmnModel model = new ApprovalDiagram().create(key, plan);
		RepositoryService repository = this.engine.getRepositoryService();
		Deployment deployment = repository.createDeployment()
			.tenantId(Long.toString(tenant))
			.name(plan.name())
			.addBpmnModel(key + ".bpmn20.xml", model)
			.deploy();
		return repository.createProcessDefinitionQuery()
			.processDefinitionTenantId(Long.toString(tenant))
			.deploymentId(deployment.getId())
			.singleResult()
			.getId();
	}

	@Override
	public String bpmn(long tenant, String definition) {
		BpmnModel model = diagram(tenant, definition);
		return new String(new BpmnXMLConverter().convertToXML(model), StandardCharsets.UTF_8);
	}

	@Override
	public void start(long tenant, long actor, String definition, long request, String title) {
		ApprovalPlan.requireLabel(title);
		String user = Long.toString(actor);
		List<UserTask> tasks = diagram(tenant, definition)
			.getMainProcess()
			.findFlowElementsOfType(UserTask.class);
		if (tasks.isEmpty() || tasks.stream().anyMatch(task -> user.equals(task.getAssignee()))) {
			throw new ServiceException(ErrorCode.FORBIDDEN, "不能审批本人发起的申请");
		}

		String previous = Authentication.getAuthenticatedUserId();
		try {
			Authentication.setAuthenticatedUserId(user);
			ProcessInstance created = this.engine.getRuntimeService()
				.createProcessInstanceBuilder()
				.processDefinitionId(definition)
				.tenantId(Long.toString(tenant))
				.businessKey(Long.toString(request))
				.name(title)
				.start();
			if (!Long.toString(tenant).equals(created.getTenantId())) {
				throw new IllegalStateException("流程未继承部署租户");
			}
		}
		finally {
			Authentication.setAuthenticatedUserId(previous);
		}
	}

	@Override
	public List<Application> mine(long tenant, long actor) {
		return this.engine.getHistoryService()
			.createHistoricProcessInstanceQuery()
			.processInstanceTenantId(Long.toString(tenant))
			.startedBy(Long.toString(actor))
			.orderByProcessInstanceStartTime()
			.desc()
			.listPage(0, PAGE_SIZE)
			.stream()
			.map(this::application)
			.toList();
	}

	@Override
	public List<PendingTask> inbox(long tenant, long actor) {
		List<Task> tasks = assigned(tenant, actor)
			.orderByTaskCreateTime()
			.asc()
			.listPage(0, PAGE_SIZE);
		if (tasks.isEmpty()) {
			return List.of();
		}
		Set<String> ids = tasks.stream()
			.map(Task::getProcessInstanceId)
			.collect(Collectors.toSet());
		Map<String, String> names = running(tenant, ids).stream()
			.collect(Collectors.toMap(ProcessInstance::getId, ProcessInstance::getName));
		return tasks.stream()
			.filter(task -> names.containsKey(task.getProcessInstanceId()))
			.map(task -> new PendingTask(task.getId(), task.getName(), names.get(task.getProcessInstanceId())))
			.toList();
	}

	@Override
	public long decide(long tenant, long actor, String task, boolean approve) {
		Task pending = assigned(tenant, actor)
			.taskId(task)
			.singleResult();
		if (pending == null) {
			throw new ServiceException(ErrorCode.NOT_FOUND);
		}
		List<ProcessInstance> instances = running(tenant, Set.of(pending.getProcessInstanceId()));
		if (instances.size() != 1) {
			throw new ServiceException(ErrorCode.NOT_FOUND);
		}

		ProcessInstance instance = instances.getFirst();
		try {
			this.engine.getTaskService().complete(pending.getId(), Map.of("approved", approve));
		}
		catch (FlowableObjectNotFoundException | FlowableOptimisticLockingException conflict) {
			throw new ServiceException(ErrorCode.CONFLICT, "任务已被处理，请刷新待办", conflict);
		}
		return Long.parseLong(instance.getBusinessKey());
	}

	private BpmnModel diagram(long tenant, String definition) {
		RepositoryService repository = this.engine.getRepositoryService();
		ProcessDefinition visible = repository.createProcessDefinitionQuery()
			.processDefinitionTenantId(Long.toString(tenant))
			.processDefinitionId(definition)
			.active()
			.singleResult();
		if (visible == null) {
			throw new ServiceException(ErrorCode.NOT_FOUND);
		}
		return repository.getBpmnModel(visible.getId());
	}

	private Application application(HistoricProcessInstance instance) {
		String state = "PENDING";
		if (instance.getEndTime() != null) {
			state = "end".equals(instance.getEndActivityId()) ? "APPROVED" : "REJECTED";
		}
		return new Application(Long.parseLong(instance.getBusinessKey()), instance.getName(), state);
	}

	private TaskQuery assigned(long tenant, long actor) {
		return this.engine.getTaskService()
			.createTaskQuery()
			.taskTenantId(Long.toString(tenant))
			.taskAssignee(Long.toString(actor))
			.active();
	}

	private List<ProcessInstance> running(long tenant, Set<String> ids) {
		return this.engine.getRuntimeService()
			.createProcessInstanceQuery()
			.processInstanceTenantId(Long.toString(tenant))
			.processInstanceIds(ids)
			.active()
			.list();
	}
}
