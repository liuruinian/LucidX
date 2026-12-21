package com.lucidx.workflow.infrastructure;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.flowable.common.engine.impl.identity.Authentication;
import org.flowable.engine.ProcessEngine;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import com.lucidx.common.core.ServiceException;
import com.lucidx.extension.ExtensionRegistration;
import com.lucidx.test.support.container.LxPostgresContainer;
import com.lucidx.workflow.domain.ApprovalPlan;
import com.lucidx.workflow.domain.ApprovalPlan.Step;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApprovalEngineIntegrationTest {
    private static final ApprovalPlan TRAVEL = new ApprovalPlan("差旅申请", List.of(
        new Step("部门负责人", 11L),
        new Step("财务复核", 12L)
    ));

    private static ProcessEngine engine;

    private static ApprovalEngine approvals;

    private static TransactionTemplate transactions;

    @BeforeAll
    static void createEngineAfterExplicitFlywayMigration() {
        var pg = LxPostgresContainer.get();
        var source = new DriverManagerDataSource(pg.getJdbcUrl(), pg.getUsername(), pg.getPassword());
        var core = Flyway.configure()
            .dataSource(source)
            .load();
        core.migrate();
        var registration = new ExtensionRegistration("workflow", 110000, 110001, List.of());
        registration.install(core);
        registration.install(core);
        core.validate();

        var manager = new DataSourceTransactionManager(source);
        transactions = new TransactionTemplate(manager);
        engine = WorkflowEngineFactory.build(source, manager);
        approvals = new ApprovalEngine(engine);
        var jdbc = new JdbcTemplate(source);
        assertThat(jdbc.queryForObject("select count(*) from lx_sys_resource where id between 110000 and 110099", Integer.class))
            .isGreaterThanOrEqualTo(10);
        assertThat(jdbc.queryForObject("select count(*) from lx_sys_role_resource where resource_id >= 110000", Integer.class))
            .isZero();
    }

    @AfterAll
    static void closeEngine() {
        if (engine != null) {
            engine.close();
        }
    }

    @Test
    void processingTasksRequiresTenantAndAssigneeAtEachStep() {
        String definition = approvals.deploy(6, 501, TRAVEL);

        String xml = approvals.bpmn(6, definition);
        assertThat(xml).contains("userTask", "BPMNDiagram", "部门负责人", "财务复核");
        assertThat(xml).doesNotContain("scriptTask", "serviceTask", "delegateExpression");
        assertThatThrownBy(() -> approvals.bpmn(5, definition)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> approvals.start(5, 10, definition, 801, "差旅")).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> approvals.start(6, 11, definition, 801, "自批")).isInstanceOf(ServiceException.class);

        approvals.start(6, 10, definition, 801, "差旅");
        assertThat(Authentication.getAuthenticatedUserId()).isNull();
        assertThat(approvals.inbox(5, 11)).isEmpty();
        assertThat(approvals.inbox(6, 12)).isEmpty();
        assertThat(approvals.mine(5, 10)).isEmpty();
        assertThat(approvals.mine(6, 11)).isEmpty();
        assertThat(approvals.mine(6, 10).getFirst().state()).isEqualTo("PENDING");
        var first = approvals.inbox(6, 11).getFirst();
        assertThat(first.node()).isEqualTo("部门负责人");
        assertThat(first.title()).isEqualTo("差旅");
        assertThatThrownBy(() -> approvals.decide(5, 11, first.id(), true)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> approvals.decide(6, 12, first.id(), true)).isInstanceOf(ServiceException.class);

        assertThat(approvals.decide(6, 11, first.id(), true)).isEqualTo(801);
        assertThatThrownBy(() -> approvals.decide(6, 11, first.id(), true)).isInstanceOf(ServiceException.class);
        var next = approvals.inbox(6, 12).getFirst();
        assertThat(next.node()).isEqualTo("财务复核");
        assertThat(approvals.decide(6, 12, next.id(), true)).isEqualTo(801);
        assertThat(approvals.inbox(6, 12)).isEmpty();
        assertThat(approvals.mine(6, 10).getFirst().state()).isEqualTo("APPROVED");
    }

    @Test
    void simultaneousOppositeDecisionsCannotBothApplyToTheSameStep() throws Exception {
        String definition = approvals.deploy(9, 503, TRAVEL);
        approvals.start(9, 30, definition, 804, "并发审批");
        var task = approvals.inbox(9, 11).getFirst();
        var ready = new CyclicBarrier(2);

        try (var workers = Executors.newFixedThreadPool(2)) {
            var approve = workers.submit(() -> decideTogether(ready, task.id(), true));
            var reject = workers.submit(() -> decideTogether(ready, task.id(), false));

            boolean advanced = approve.get(30, TimeUnit.SECONDS);
            boolean rejected = reject.get(30, TimeUnit.SECONDS);
            assertThat(advanced).isNotEqualTo(rejected);
            assertThat(approvals.mine(9, 30).getFirst().state()).isEqualTo(advanced ? "PENDING" : "REJECTED");
            assertThat(approvals.inbox(9, 12)).hasSize(advanced ? 1 : 0);
        }
    }

    private static boolean decideTogether(CyclicBarrier ready, String task, boolean approve) throws Exception {
        ready.await(10, TimeUnit.SECONDS);
        try {
            approvals.decide(9, 11, task, approve);
            return true;
        } catch (ServiceException stale) {
            assertThat(stale.getCode()).isIn(
                com.lucidx.common.core.ErrorCode.CONFLICT.getCode(),
                com.lucidx.common.core.ErrorCode.NOT_FOUND.getCode()
            );
            return false;
        }
    }

    @Test
    void springRollbackUndoesEngineTransitionsAndRejectionEndsTheWholeProcess() {
        String definition = approvals.deploy(8, 502, TRAVEL);

        transactions.executeWithoutResult(status -> {
            approvals.start(8, 20, definition, 802, "撤回事务");
            status.setRollbackOnly();
        });
        assertThat(approvals.mine(8, 20)).isEmpty();
        assertThat(approvals.inbox(8, 11)).isEmpty();

        approvals.start(8, 20, definition, 803, "待驳回");
        var task = approvals.inbox(8, 11).getFirst();
        transactions.executeWithoutResult(status -> {
            approvals.decide(8, 11, task.id(), true);
            status.setRollbackOnly();
        });
        assertThat(approvals.inbox(8, 11).getFirst()).isEqualTo(task);

        approvals.decide(8, 11, task.id(), false);
        assertThat(approvals.inbox(8, 11)).isEmpty();
        assertThat(approvals.inbox(8, 12)).isEmpty();
        assertThat(approvals.mine(8, 20).getFirst().state()).isEqualTo("REJECTED");
        var history = engine.getHistoryService()
            .createHistoricProcessInstanceQuery()
            .processInstanceTenantId("8")
            .startedBy("20")
            .singleResult();
        assertThat(history.getDeleteReason()).isNull();
        assertThat(history.getEndActivityId()).isEqualTo("rejected1");
        assertThat(approvals.bpmn(8, definition)).contains("exclusiveGateway", "rejected1", "rejected2");
    }
}
