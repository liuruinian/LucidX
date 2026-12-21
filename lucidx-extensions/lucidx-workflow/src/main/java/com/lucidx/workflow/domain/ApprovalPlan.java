package com.lucidx.workflow.domain;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

import com.lucidx.common.core.ServiceException;

/** 仅接受有界的串行审批。定义内容不包含任意表达式、脚本、XML 或服务类名。 */
public record ApprovalPlan(
    String name,
    List<Step> steps
) {
    private static final Pattern LABEL = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N} _（）().、-]{0,59}");

    public ApprovalPlan {
        requireLabel(name);
        if (steps == null || steps.isEmpty() || steps.size() > 12 || steps.stream().anyMatch(Objects::isNull)) {
            throw ServiceException.paramInvalid("流程需有 1 至 12 个有效节点");
        }
        steps = List.copyOf(steps);
        var reviewers = new HashSet<Long>();
        for (Step step : steps) {
            if (!reviewers.add(step.reviewerId())) {
                throw ServiceException.paramInvalid("审批人不能重复");
            }
        }
    }

    public List<Long> reviewers() {
        return steps.stream()
            .map(Step::reviewerId)
            .toList();
    }

    public static void requireLabel(String name) {
        if (name == null || !LABEL.matcher(name).matches()) {
            throw ServiceException.paramInvalid("名称需以文字或数字开头，最长 60 字，不支持表达式");
        }
    }

    public record Step(
        String name,
        Long reviewerId
    ) {
        public Step {
            requireLabel(name);
            if (reviewerId == null || reviewerId <= 0) {
                throw ServiceException.paramInvalid("审批人无效");
            }
        }
    }
}
