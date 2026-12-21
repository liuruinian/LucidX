package com.lucidx.report.adapter.web;

import com.lucidx.report.app.ReportService;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ReportController.class, ReportService.class})
public class ReportEndpoints {
}
