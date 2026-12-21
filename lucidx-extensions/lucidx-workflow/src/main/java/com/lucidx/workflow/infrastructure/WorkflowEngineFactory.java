package com.lucidx.workflow.infrastructure;
import java.util.Map;

import javax.sql.DataSource;

import org.flowable.engine.ProcessEngine;
import org.flowable.engine.ProcessEngineConfiguration;
import org.flowable.spring.SpringProcessEngineConfiguration;
import org.springframework.transaction.PlatformTransactionManager;

public final class WorkflowEngineFactory {
    private WorkflowEngineFactory() {
    }

    public static ProcessEngine build(DataSource dataSource, PlatformTransactionManager manager) {
        var configuration = new SpringProcessEngineConfiguration();
        configuration.setEngineName("lucidx-workflow");
        configuration.setDataSource(dataSource);
        configuration.setTransactionManager(manager);
        configuration.setDatabaseSchemaUpdate(ProcessEngineConfiguration.DB_SCHEMA_UPDATE_FALSE);
        configuration.setDisableIdmEngine(true);
        configuration.setDisableEventRegistry(true);
        configuration.setAsyncExecutorActivate(false);
        configuration.setAsyncHistoryEnabled(false);
        configuration.setCreateDiagramOnDeploy(false);
        configuration.setEnableSafeBpmnXml(true);
        configuration.setBeans(Map.of());
        configuration.setHistory("audit");
        return configuration.buildProcessEngine();
    }
}
