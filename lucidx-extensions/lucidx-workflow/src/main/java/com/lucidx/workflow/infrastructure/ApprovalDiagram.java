package com.lucidx.workflow.infrastructure;

import java.util.List;

import com.lucidx.workflow.domain.ApprovalPlan;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.EndEvent;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.GraphicInfo;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;

/** 图形坐标同时写入 BPMN DI，可在标准设计器中查看生成的定义。 */
final class ApprovalDiagram {
	private static final int CENTER_Y = 100;

	private final BpmnModel model = new BpmnModel();

	private final Process process = new Process();

	private FlowNode previous;

	private int nextX = 40;

	BpmnModel create(String key, ApprovalPlan plan) {
		this.process.setId(key);
		this.process.setName(plan.name());
		this.process.setExecutable(true);
		this.model.addProcess(this.process);
		append(new StartEvent(), "start", 30, 30);
		int index = 0;
		for (ApprovalPlan.Step step : plan.steps()) {
			UserTask task = new UserTask();
			task.setName(step.name());
			task.setAssignee(step.reviewerId().toString());
			index++;
			append(task, "review" + index, 140, 80);
			ExclusiveGateway decision = new ExclusiveGateway();
			append(decision, "decision" + index, 44, 44);
			rejectBranch(decision, index);
		}
		append(new EndEvent(), "end", 30, 30);
		return this.model;
	}

	private void rejectBranch(ExclusiveGateway decision, int index) {
		EndEvent stop = new EndEvent();
		stop.setId("rejected" + index);
		stop.setName("驳回");
		this.process.addFlowElement(stop);
		SequenceFlow edge = new SequenceFlow(decision.getId(), stop.getId());
		edge.setId("reject" + index);
		edge.setName("驳回");
		decision.setDefaultFlow(edge.getId());
		this.process.addFlowElement(edge);

		GraphicInfo gateway = this.model.getGraphicInfo(decision.getId());
		double positionX = gateway.getX() + gateway.getWidth() / 2;
		this.model.addGraphicInfo(stop.getId(), new GraphicInfo(positionX - 15, 190, 30, 30));
		this.model.addFlowGraphicInfoList(edge.getId(), List.of(
			new GraphicInfo(positionX, gateway.getY() + gateway.getHeight()),
			new GraphicInfo(positionX, 190)
		));
	}

	private void append(FlowNode node, String key, int width, int height) {
		node.setId(key);
		this.process.addFlowElement(node);
		this.model.addGraphicInfo(key, new GraphicInfo(this.nextX, CENTER_Y - height / 2.0, width, height));
		if (this.previous != null) {
			SequenceFlow flow = new SequenceFlow(this.previous.getId(), node.getId());
			flow.setId("to_" + key);
			if (this.previous instanceof ExclusiveGateway) {
				// 仅使用服务端固定布尔条件。两种决定都原子完成同一个 taskId。
				flow.setConditionExpression("${approved}");
				flow.setName("通过");
			}
			this.process.addFlowElement(flow);
			GraphicInfo source = this.model.getGraphicInfo(this.previous.getId());
			this.model.addFlowGraphicInfoList(flow.getId(), List.of(
				new GraphicInfo(source.getX() + source.getWidth(), CENTER_Y),
				new GraphicInfo(this.nextX, CENTER_Y)
			));
		}
		this.previous = node;
		this.nextX += width + 64;
	}
}
