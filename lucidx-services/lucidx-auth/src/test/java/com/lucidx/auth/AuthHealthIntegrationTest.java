package com.lucidx.auth;

import com.lucidx.test.support.health.ServiceHealthContract;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(classes = LxAuthApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"spring.cloud.nacos.config.enabled=false", "spring.cloud.nacos.discovery.enabled=false"})
class AuthHealthIntegrationTest extends ServiceHealthContract {

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        redis(registry);
    }
}
