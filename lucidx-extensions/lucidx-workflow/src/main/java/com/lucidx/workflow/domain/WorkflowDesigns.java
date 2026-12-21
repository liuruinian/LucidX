package com.lucidx.workflow.domain;
import java.util.List;
import java.util.Optional;

public interface WorkflowDesigns {
    boolean activeReviewers(List<Long> reviewers);

    void publish(Design design, long actor);

    List<Design> list();

    Optional<String> readable(long id);

    boolean canStart(long id);

    record Design(
        long id,
        String name,
        String definitionId,
        int stepCount
    ) {
    }
}
