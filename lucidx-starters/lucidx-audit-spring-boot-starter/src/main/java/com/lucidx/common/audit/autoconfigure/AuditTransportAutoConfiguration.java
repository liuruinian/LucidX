package com.lucidx.common.audit.autoconfigure;

import com.lucidx.common.audit.property.AuditProperties;
import com.lucidx.common.audit.redis.*;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@AutoConfiguration(afterName = {"org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration", "org.springframework.boot.autoconfigure.data.redis.RedisReactiveAutoConfiguration", "org.springframework.boot.autoconfigure.web.reactive.function.client.WebClientAutoConfiguration"})
@ConditionalOnClass({ReactiveStringRedisTemplate.class, WebClient.class})
@ConditionalOnProperty(prefix = "lucidx.audit", name = "enabled", matchIfMissing = true)
@Conditional(AuditRemoteSourceCondition.class)
@EnableConfigurationProperties(AuditProperties.class)
public class AuditTransportAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(StringRedisTemplate.class)
    @ConditionalOnProperty(prefix = "lucidx.audit", name = "source", havingValue = "AUTH")
    public SyncAuditPublisher lxSyncAuditPublisher(StringRedisTemplate redis, AuditProperties properties) {
        return new SyncAuditPublisher(redis, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(ReactiveStringRedisTemplate.class)
    public ReactiveAuditQueue lxReactiveAuditQueue(ReactiveStringRedisTemplate redis, AuditProperties properties) {
        return new ReactiveAuditQueue(redis, properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(WebClient.Builder.class)
    public AuditDelivery lxAuditDelivery(ObjectProvider<WebClient.Builder> builders, AuditProperties properties) {
        // 服务可能同时声明普通与负载均衡 Builder；无法唯一确定时回退普通 Builder，避免启动注入歧义。
        return new HttpAuditDelivery(builders.getIfUnique(WebClient::builder), properties);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean({ReactiveAuditQueue.class, AuditDelivery.class})
    public AuditRelay lxAuditRelay(ReactiveAuditQueue queue, AuditDelivery delivery) {
        return new AuditRelay(queue, delivery);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication
    @ConditionalOnProperty(prefix = "lucidx.audit.delivery", name = "enabled", matchIfMissing = true)
    @EnableScheduling
    static class Jobs {
        @Bean
        @ConditionalOnBean(AuditRelay.class)
        public Task auditDeliveryTask(AuditRelay relay) {
            return new Task(relay);
        }
    }

    public static class Task {
        private final AuditRelay relay;

        public Task(AuditRelay relay) {
            this.relay = relay;
        }

        @Scheduled(fixedDelayString = "${lucidx.audit.delivery.delay-ms:3000}")
        public Mono<Integer> deliver() {
            return Mono.defer(relay::drain).onErrorReturn(0);
        }
    }
}
