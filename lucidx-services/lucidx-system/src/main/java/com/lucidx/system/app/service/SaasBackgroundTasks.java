package com.lucidx.system.app.service;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import com.lucidx.common.notify.NotificationDispatcher;
import com.lucidx.system.domain.gateway.FileCleanupGateway;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableScheduling
public class SaasBackgroundTasks {
    @Bean
    @ConditionalOnProperty(name = "lucidx.notify.enabled", havingValue = "true", matchIfMissing = true)
    Delivery delivery(NotificationDispatcher dispatcher) {
        return new Delivery(dispatcher);
    }

    @Bean
    @ConditionalOnProperty(name = "lucidx.storage.enabled", havingValue = "true")
    Cleanup cleanup(FileCleanupGateway files) {
        return new Cleanup(files);
    }

    record Delivery(NotificationDispatcher dispatcher) {
        @Scheduled(fixedDelayString = "${lucidx.notify.delay-ms:3000}")
        public void dispatch() {
            dispatcher.dispatch(20);
        }
    }

    record Cleanup(FileCleanupGateway files) {
        @Scheduled(fixedDelayString = "${lucidx.storage.cleanup-delay-ms:30000}")
        public void clean() {
            files.clean(10);
        }
    }
}
