package com.lucidx.report.infrastructure;

import com.lucidx.report.domain.ReportDocument;
import com.lucidx.report.infrastructure.mapper.ReportMapper;
import org.mybatis.spring.annotation.MapperScan;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@MapperScan(basePackageClasses = ReportMapper.class)
@Import(MapperLedger.class)
@EnableConfigurationProperties(ReportProperties.class)
public class ReportInfrastructure {
	@Bean
	@ConditionalOnMissingBean(ReportDocument.Renderer.class)
	ReportDocument.Renderer reportRenderer(ReportProperties properties) {
		return new ReportDocuments(properties.font());
	}
}
