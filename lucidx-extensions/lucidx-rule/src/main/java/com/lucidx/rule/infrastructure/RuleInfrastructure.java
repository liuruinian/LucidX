package com.lucidx.rule.infrastructure;

import com.lucidx.rule.infrastructure.mapper.RuleMapper;
import org.mybatis.spring.annotation.MapperScan;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@MapperScan(basePackageClasses = RuleMapper.class)
@Import(MapperRuleBook.class)
public class RuleInfrastructure {
}
