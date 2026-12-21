package com.lucidx.workflow.adapter.web;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.lucidx.workflow.app.WorkflowService;

@Configuration(proxyBeanMethods = false)
@Import({WorkflowController.class, WorkflowService.class})
public class WorkflowEndpoints {
}
