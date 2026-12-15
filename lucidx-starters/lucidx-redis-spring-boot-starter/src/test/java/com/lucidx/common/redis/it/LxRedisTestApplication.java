package com.lucidx.common.redis.it;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;

/**
 * 集成测试用最小上下文：真实 Lettuce 连接工厂 + 真实 Redisson + 真实 LxLock。
 *
 * <p>不用 {@code @SpringBootApplication}：R5 约定只有 {@code lucidx-services/*} 能持有启动类。</p>
 */
@SpringBootConfiguration
@EnableAutoConfiguration
class LxRedisTestApplication {
}
