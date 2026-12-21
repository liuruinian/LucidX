package com.lucidx.system;

import com.lucidx.test.support.health.ServiceHealthContract;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(classes = LxSystemApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.cloud.nacos.config.enabled=false", "spring.cloud.nacos.discovery.enabled=false"})
class SystemHealthIntegrationTest extends ServiceHealthContract {

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        postgres(registry);
    }
}
