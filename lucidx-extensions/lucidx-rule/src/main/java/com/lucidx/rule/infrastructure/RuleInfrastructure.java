package com.lucidx.rule.infrastructure;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.lucidx.rule.infrastructure.mapper.RuleMapper;

@Configuration(proxyBeanMethods = false)
@MapperScan(basePackageClasses = RuleMapper.class)
@Import(MapperRuleBook.class)
public class RuleInfrastructure {
}
