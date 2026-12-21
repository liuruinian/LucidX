package com.lucidx.workflow.app;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import com.lucidx.workflow.domain.ApprovalPlan;

public record PublishWorkflow(
    @NotBlank @Size(max = 60) String name,
    @NotNull @Size(min = 1, max = 12) List<@Valid @NotNull Step> steps
) {
    ApprovalPlan toPlan() {
        var nodes = steps.stream()
            .map(step -> new ApprovalPlan.Step(step.name(), step.reviewerId()))
            .toList();
        return new ApprovalPlan(name, nodes);
    }

    public record Step(
        @NotBlank @Size(max = 60) String name,
        @NotNull @Positive Long reviewerId
    ) {
    }
}
