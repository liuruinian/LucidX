package com.lucidx.workflow.domain;
import java.util.List;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;

import com.lucidx.common.core.ServiceException;
import com.lucidx.workflow.domain.ApprovalPlan.Step;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApprovalPlanTest {
    @Test
    void nodeOrderAndReviewersAreImmutableAndNamesCannotContainExpressions() {
        var first = new Step("组长审批", 11L);
        var second = new Step("财务复核", 12L);
        var plan = new ApprovalPlan("差旅审批", List.of(first, second));

        assertThat(plan.reviewers()).containsExactly(11L, 12L);
        assertThatThrownBy(() -> plan.steps().clear()).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> new Step("${bean}", 9L)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new Step("拒绝", 0L)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new ApprovalPlan("<script>", List.of(first))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new ApprovalPlan("空审批", List.of())).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new ApprovalPlan("重复", List.of(first, first))).isInstanceOf(ServiceException.class);
        var steps = LongStream.rangeClosed(1, 13)
            .mapToObj(id -> new Step("审批", id))
            .toList();
        assertThatThrownBy(() -> new ApprovalPlan("超限", steps)).isInstanceOf(ServiceException.class);
    }
}
