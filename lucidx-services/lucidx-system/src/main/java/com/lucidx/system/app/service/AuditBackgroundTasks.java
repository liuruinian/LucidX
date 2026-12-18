package com.lucidx.system.app.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 只在真实 Servlet 服务启动后台任务，隔离持久化测试手动执行以验证恢复和失败。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableScheduling
public class AuditBackgroundTasks {
    @Bean
    @ConditionalOnProperty(prefix = "lucidx.audit.collector", name = "enabled", matchIfMissing = true)
    public Collector auditCollector(AuditService service) {
        return new Collector(service);
    }

    @Bean
    @ConditionalOnProperty(prefix = "lucidx.audit.retention", name = "cleanup-enabled", havingValue = "true")
    public Cleanup auditCleanup(AuditService service) {
        return new Cleanup(service);
    }

    public static class Collector {
        private static final Logger log = LoggerFactory.getLogger(Collector.class);
        private final AuditService service;

        public Collector(AuditService service) {
            this.service = service;
        }

        @Scheduled(fixedDelayString = "${lucidx.audit.collector.delay-ms:3000}")
        public void tick() {
            try {
                service.collect();
            } catch (RuntimeException error) {
                log.error("AUDIT_COLLECT_FAILED errorType={}", error.getClass().getSimpleName());
            }
        }
    }

    public static class Cleanup {
        private final AuditService service;

        public Cleanup(AuditService service) {
            this.service = service;
        }

        @Scheduled(fixedDelayString = "${lucidx.audit.retention.cleanup-delay-ms:86400000}")
        public void tick() {
            service.purgeExpired();
        }
    }
}
