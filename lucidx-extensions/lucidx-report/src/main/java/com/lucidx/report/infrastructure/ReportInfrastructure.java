package com.lucidx.report.infrastructure;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.lucidx.report.domain.ReportDocument;
import com.lucidx.report.infrastructure.mapper.ReportMapper;

@Configuration(proxyBeanMethods = false)
@MapperScan(basePackageClasses = ReportMapper.class)
@Import(MapperLedger.class)
public class ReportInfrastructure {
    @Bean
    @ConditionalOnMissingBean(ReportDocument.Renderer.class)
    ReportDocument.Renderer reportRenderer(@Value("${lucidx.extensions.report.font:}") String path) {
        return new ReportDocuments(path);
    }
}
