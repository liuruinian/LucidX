package com.lucidx.workflow.infrastructure;

import javax.sql.DataSource;

import com.lucidx.workflow.domain.ApprovalRuntime;
import com.lucidx.workflow.infrastructure.mapper.WorkflowMapper;
import org.flowable.engine.ProcessEngine;
import org.mybatis.spring.annotation.MapperScan;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
@MapperScan(basePackageClasses = WorkflowMapper.class)
@Import(MapperWorkflowDesigns.class)
public class WorkflowInfrastructure {
	@Bean(destroyMethod = "close")
	@DependsOn("workflowResources")
	@ConditionalOnMissingBean(ApprovalRuntime.class)
	ProcessEngine approvalProcessEngine(DataSource dataSource, PlatformTransactionManager transactions) {
		return WorkflowEngineFactory.build(dataSource, transactions);
	}

	@Bean
	@ConditionalOnMissingBean(ApprovalRuntime.class)
	ApprovalRuntime approvalRuntime(ProcessEngine engine) {
		return new ApprovalEngine(engine);
	}
}
