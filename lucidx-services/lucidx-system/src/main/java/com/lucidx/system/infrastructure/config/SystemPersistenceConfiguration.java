package com.lucidx.system.infrastructure.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * 持久化装配：Mapper 扫描入口。
 *
 * <p>把 {@code @MapperScan} 显式写出来，而不是靠 MyBatis 的自动扫描（它只扫启动类所在包），
 * 是因为服务会随四大域不断长大，显式声明让"哪些包里有 Mapper"有唯一答案。</p>
 */
@Configuration(proxyBeanMethods = false)
@MapperScan("com.lucidx.system.infrastructure.mapper")
public class SystemPersistenceConfiguration {
}
