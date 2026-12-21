package com.lucidx.workflow.domain;
import java.util.List;

public interface ApprovalRuntime {
    String deploy(long tenant, long design, ApprovalPlan plan);

    String bpmn(long tenant, String definition);

    void start(long tenant, long actor, String definition, long request, String title);

    List<Application> mine(long tenant, long actor);

    List<PendingTask> inbox(long tenant, long actor);

    long decide(long tenant, long actor, String task, boolean approve);

    record Application(
        long id,
        String title,
        String state
    ) {
    }

    record PendingTask(
        String id,
        String node,
        String title
    ) {
    }
}
