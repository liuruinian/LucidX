package com.lucidx.system.app;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * 测试专用启动类：只装配 app 与 infrastructure 两层。
 *
 * <p>不扫 adapter，也不启动 Web：持久化用例需要的是真实拦截器链与数据源，
 * 把安全过滤器链拉进来只会让上下文变慢、失败信息变远。</p>
 */
@SpringBootApplication(scanBasePackages = {
    "com.lucidx.system.app",
    "com.lucidx.system.infrastructure"
})
public class SystemPersistenceTestApplication {

    @Bean
    ObjectMapper objectMapper() {
        return new ObjectMapper();
    }
}
