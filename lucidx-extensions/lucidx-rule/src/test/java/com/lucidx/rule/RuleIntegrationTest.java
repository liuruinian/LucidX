package com.lucidx.rule;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import com.lucidx.common.core.ServiceException;
import com.lucidx.common.rule.autoconfigure.RuleAutoConfiguration;
import com.lucidx.extension.fixture.ExtensionHost;
import com.lucidx.rule.adapter.web.RuleController;
import com.lucidx.rule.app.RuleService.Definition;
import com.lucidx.rule.app.RuleService.Evaluation;
import com.lucidx.rule.app.RuleService.Trial;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RuleIntegrationTest {
    private static final List<String> RIGHTS = List.of("system:rule:list", "system:rule:design", "system:rule:execute");

    @Test
    void trialAndPersistedExecutionUseTheSameGraphAndCheckRowAndOperationPermissions() {
        ExtensionHost.enabled("rule", RuleAutoConfiguration.class).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(RuleController.class);
            var controller = context.getBean(RuleController.class);
            String dsl = """
                start IF amount >= 1000 THEN check ELSE pass
                check IF quantity >= 5 THEN hold ELSE pass
                hold RETURN 复核
                pass RETURN 放行
                """;
            var design = new Definition("订单门槛", dsl);
            var values = Map.of("amount", BigDecimal.valueOf(1000), "quantity", BigDecimal.TEN);
            var input = new Evaluation(values);

            var trial = ExtensionHost.as(8000, 12, RIGHTS, () -> controller.trial(new Trial(dsl, values)).data());
            assertThat(trial.result()).isEqualTo("复核");
            assertThat(trial.path()).containsExactly("start", "check", "hold");
            assertThat(ExtensionHost.as(8000, 12, RIGHTS, () -> controller.list().data())).isEmpty();
            assertThatThrownBy(() -> ExtensionHost.as(8000, 12, RIGHTS,
                () -> controller.publish(new Definition("注入", "start RETURN X; SELECT 1"))))
                .isInstanceOf(ServiceException.class);

            long id = ExtensionHost.as(8000, 12, RIGHTS, () -> controller.publish(design).data());
            assertThat(ExtensionHost.as(8000, 12, RIGHTS, () -> controller.evaluate(id, input).data())).isEqualTo(trial);
            assertThat(ExtensionHost.as(8000, 12, RIGHTS, () -> controller.list().data().getFirst().source())).isEqualTo(dsl);
            assertThat(ExtensionHost.as(8001, 12, RIGHTS, () -> controller.list().data())).isEmpty();
            assertThatThrownBy(() -> ExtensionHost.as(8001, 12, RIGHTS, () -> controller.evaluate(id, input)))
                .isInstanceOf(ServiceException.class);
            assertThatThrownBy(() -> ExtensionHost.as(8000, 13, RIGHTS, () -> controller.evaluate(id, input)))
                .isInstanceOf(ServiceException.class);
            assertThatThrownBy(() -> ExtensionHost.as(8000, 12, List.of("system:rule:list"), () -> controller.evaluate(id, input)))
                .isInstanceOf(AccessDeniedException.class);
            assertThat(context.getBean(ExtensionHost.Events.class).received)
                .anyMatch(event -> "system:rule:execute".equals(event.operation()) && Long.toString(id).equals(event.targetId()));
        });
    }
}
