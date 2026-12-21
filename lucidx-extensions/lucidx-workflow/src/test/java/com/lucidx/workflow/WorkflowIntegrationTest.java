package com.lucidx.workflow;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;

import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.workflow.autoconfigure.WorkflowAutoConfiguration;
import com.lucidx.extension.fixture.ExtensionHost;
import com.lucidx.workflow.adapter.web.WorkflowController;
import com.lucidx.workflow.app.PublishWorkflow;
import com.lucidx.workflow.app.PublishWorkflow.Step;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkflowIntegrationTest {
    private static final List<String> RIGHTS = List.of(
        "system:workflow:list",
        "system:workflow:design",
        "system:workflow:start",
        "system:workflow:decide",
        "system:user:list"
    );

    @Test
    void scopedDefinitionsCannotLeakAndEngineTransactionsRollBackWithAudit() {
        ExtensionHost.enabled("workflow", WorkflowAutoConfiguration.class).run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(WorkflowController.class);
            var controller = context.getBean(WorkflowController.class);
            var events = context.getBean(ExtensionHost.Events.class);
            var db = new JdbcTemplate(context.getBean(javax.sql.DataSource.class));
            db.update("""
                insert into lx_sys_user(id, tenant_id, username, password_hash)
                values (7001, 7100, 'reviewer', '!'), (7002, 7200, 'outside', '!')
                """);
            var valid = new PublishWorkflow("评审", List.of(new Step("经理审批", 7001L)));
            var foreign = new PublishWorkflow("评审", List.of(new Step("经理审批", 7002L)));

            assertThatThrownBy(() -> ExtensionHost.as(7100, 7030, List.of(), () -> controller.publish(valid)))
                .isInstanceOf(AccessDeniedException.class);
            assertThatThrownBy(() -> ExtensionHost.as(7100, 7030, RIGHTS, () -> controller.publish(foreign)))
                .isInstanceOf(ServiceException.class);
            long id = ExtensionHost.as(7100, 7030, RIGHTS, () -> controller.publish(valid).data());
            assertThat(ExtensionHost.as(7100, 7030, RIGHTS, () -> controller.bpmn(id).data())).contains("经理审批");
            assertThat(ExtensionHost.as(7200, 7030, RIGHTS, () -> controller.list().data().designs())).isEmpty();
            assertThat(ExtensionHost.as(7100, 7099, RIGHTS, () -> controller.list().data().designs())).isEmpty();
            assertThatThrownBy(() -> ExtensionHost.as(7200, 7030, RIGHTS, () -> controller.bpmn(id)))
                .isInstanceOf(ServiceException.class);
            var form = new WorkflowController.Start("批量采购");
            assertThatThrownBy(() -> ExtensionHost.as(7100, 7099, RIGHTS, () -> controller.start(id, form)))
                .isInstanceOf(ServiceException.class);

            events.reject = true;
            assertThatThrownBy(() -> ExtensionHost.as(7100, 7030, RIGHTS, () -> controller.start(id, form)))
                .hasMessageContaining("模拟审计存储拒绝");
            events.reject = false;
            assertThat(ExtensionHost.as(7100, 7001, RIGHTS, () -> controller.tasks().data())).isEmpty();

            long request = ExtensionHost.as(7100, 7030, RIGHTS, () -> controller.start(id, form).data());
            var task = ExtensionHost.as(7100, 7001, RIGHTS, () -> controller.tasks().data().getFirst());
            var response = new WorkflowController.Decision(true);
            long decided = ExtensionHost.as(7100, 7001, RIGHTS, () -> controller.decide(task.id(), response).data());
            assertThat(decided).isEqualTo(request);
            assertThat(ExtensionHost.as(7100, 7030, RIGHTS, () -> controller.list().data().mine().getFirst().state()))
                .isEqualTo("APPROVED");
            assertThat(events.received).anySatisfy(event -> {
                assertThat(event.tenantId()).isEqualTo(7100L);
                assertThat(event.targetId()).isEqualTo(Long.toString(request));
                assertThat(event.outcome()).isEqualTo(AuditEvent.Outcome.SUCCESS);
                assertThat(event.operation()).isEqualTo("system:workflow:decide");
            });
        });
    }
}
