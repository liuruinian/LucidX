package com.lucidx.report.adapter.web;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.lucidx.report.app.ReportService;

@Configuration(proxyBeanMethods = false)
@Import({ReportController.class, ReportService.class})
public class ReportEndpoints {
}
