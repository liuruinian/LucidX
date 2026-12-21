package com.lucidx.workflow.infrastructure;
import java.util.List;

import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.EndEvent;
import org.flowable.bpmn.model.ExclusiveGateway;
import org.flowable.bpmn.model.FlowNode;
import org.flowable.bpmn.model.GraphicInfo;
import org.flowable.bpmn.model.Process;
import org.flowable.bpmn.model.SequenceFlow;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;

import com.lucidx.workflow.domain.ApprovalPlan;

/** 图形坐标同时写入 BPMN DI，可在标准设计器中查看生成的定义。 */
final class ApprovalDiagram {
    private static final int CENTER_Y = 100;

    private final BpmnModel model = new BpmnModel();

    private final Process process = new Process();

    private FlowNode previous;

    private int nextX = 40;

    BpmnModel create(String key, ApprovalPlan plan) {
        process.setId(key);
        process.setName(plan.name());
        process.setExecutable(true);
        model.addProcess(process);
        append(new StartEvent(), "start", 30, 30);
        int index = 0;
        for (var step : plan.steps()) {
            var task = new UserTask();
            task.setName(step.name());
            task.setAssignee(step.reviewerId().toString());
            index++;
            append(task, "review" + index, 140, 80);
            var decision = new ExclusiveGateway();
            append(decision, "decision" + index, 44, 44);
            rejectBranch(decision, index);
        }
        append(new EndEvent(), "end", 30, 30);
        return model;
    }

    private void rejectBranch(ExclusiveGateway decision, int index) {
        var stop = new EndEvent();
        stop.setId("rejected" + index);
        stop.setName("驳回");
        process.addFlowElement(stop);
        var edge = new SequenceFlow(decision.getId(), stop.getId());
        edge.setId("reject" + index);
        edge.setName("驳回");
        decision.setDefaultFlow(edge.getId());
        process.addFlowElement(edge);

        var gateway = model.getGraphicInfo(decision.getId());
        double x = gateway.getX() + gateway.getWidth() / 2;
        model.addGraphicInfo(stop.getId(), new GraphicInfo(x - 15, 190, 30, 30));
        model.addFlowGraphicInfoList(edge.getId(), List.of(
            new GraphicInfo(x, gateway.getY() + gateway.getHeight()),
            new GraphicInfo(x, 190)
        ));
    }

    private void append(FlowNode node, String key, int width, int height) {
        node.setId(key);
        process.addFlowElement(node);
        model.addGraphicInfo(key, new GraphicInfo(nextX, CENTER_Y - height / 2.0, width, height));
        if (previous != null) {
            var flow = new SequenceFlow(previous.getId(), node.getId());
            flow.setId("to_" + key);
            if (previous instanceof ExclusiveGateway) {
                // 仅使用服务端固定布尔条件。两种决定都原子完成同一个 taskId。
                flow.setConditionExpression("${approved}");
                flow.setName("通过");
            }
            process.addFlowElement(flow);
            var source = model.getGraphicInfo(previous.getId());
            model.addFlowGraphicInfoList(flow.getId(), List.of(
                new GraphicInfo(source.getX() + source.getWidth(), CENTER_Y),
                new GraphicInfo(nextX, CENTER_Y)
            ));
        }
        previous = node;
        nextX += width + 64;
    }
}
