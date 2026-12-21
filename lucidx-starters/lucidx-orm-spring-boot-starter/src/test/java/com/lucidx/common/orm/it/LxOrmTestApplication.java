package com.lucidx.common.orm.it;

import org.mybatis.spring.annotation.MapperScan;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;

/**
 * 集成测试用的最小应用上下文。
 *
 * <p>刻意不用 {@code @SpringBootApplication}：R5 约定只有 {@code lucidx-services/*} 能持有启动类，
 * starter 的测试用 {@code @SpringBootConfiguration} 足够拉起自动装配。</p>
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@MapperScan("com.lucidx.common.orm.it")
class LxOrmTestApplication {
}
