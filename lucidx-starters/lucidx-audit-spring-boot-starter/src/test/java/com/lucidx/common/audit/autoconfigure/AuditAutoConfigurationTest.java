package com.lucidx.common.audit.autoconfigure;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisReactiveAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.reactive.function.client.WebClient;

import com.lucidx.common.audit.AuditActor;
import com.lucidx.common.audit.AuditActorProvider;
import com.lucidx.common.audit.AuditEvent;
import com.lucidx.common.audit.AuditEventSink;
import com.lucidx.common.audit.aspect.AuditAspect;
import com.lucidx.common.audit.redis.AuditDelivery;
import com.lucidx.common.audit.redis.AuditRelay;
import com.lucidx.common.audit.redis.ReactiveAuditQueue;
import com.lucidx.common.audit.redis.SyncAuditPublisher;
import com.lucidx.common.core.ServiceException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

@DisplayName("审计 Starter 自动装配")
class AuditAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AuditAutoConfiguration.class));

    private static ApplicationContextRunner transport(String source) {
        return new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AuditTransportAutoConfiguration.class))
            .withPropertyValues("lucidx.audit.source=" + source)
            .withBean(ReactiveStringRedisTemplate.class, () -> mock(ReactiveStringRedisTemplate.class))
            .withBean(WebClient.Builder.class, WebClient::builder);
    }

    @Test
    @DisplayName("有条件装配：存在事务管理器时创建切面、默认主体与失败关闭的发送源")
    void shouldAssembleWhenTransactionManagerExists() {
        runner.withBean(PlatformTransactionManager.class, NoopTransactions::new).run(context -> {
            assertThat(context).hasSingleBean(AuditAspect.class);
            assertThat(context).hasSingleBean(AuditActorProvider.class);
            assertThat(context).hasSingleBean(AuditEventSink.class);
            assertThat(context.getBean(AuditActorProvider.class).currentActor())
                .isEqualTo(AuditActor.unknown(null));
            AuditEvent event = new AuditEvent("8f4b5e8e-2c6d-4ad4-9f4c-5b1f0d2a8c11", AuditEvent.Source.SYSTEM,
                8L, AuditEvent.Kind.UNKNOWN, null, null, "it:op", "USER", "3100",
                AuditEvent.Outcome.SUCCESS, Instant.parse("2026-12-18T09:30:00Z"), null, Map.of());
            assertThatThrownBy(() -> context.getBean(AuditEventSink.class).append(event))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("未配置审计持久发送源");
        });
    }

    @Test
    void createsAuditPublishersAfterBootHasCreatedBothRedisTemplates() {
        var application = new ApplicationContextRunner()
            .withPropertyValues("lucidx.audit.source=AUTH")
            .withConfiguration(AutoConfigurations.of(
                DataRedisAutoConfiguration.class,
                DataRedisReactiveAutoConfiguration.class,
                AuditTransportAutoConfiguration.class
            ));

        application.run(context -> {
            assertThat(context).hasSingleBean(StringRedisTemplate.class);
            assertThat(context).hasSingleBean(ReactiveStringRedisTemplate.class);
            assertThat(context).hasSingleBean(SyncAuditPublisher.class);
            assertThat(context).hasSingleBean(ReactiveAuditQueue.class);
            assertThat(context).hasSingleBean(AuditRelay.class);
        });
    }

    @Test
    void assemblesAuditAspectAfterSpringBootJdbcTransactionManagement() {
        var application = new ApplicationContextRunner()
            .withBean(DataSource.class, () -> mock(DataSource.class))
            .withConfiguration(AutoConfigurations.of(
                AuditAutoConfiguration.class,
                DataSourceTransactionManagerAutoConfiguration.class
            ));

        application.run(context -> {
            assertThat(context).hasSingleBean(PlatformTransactionManager.class);
            assertThat(context).hasSingleBean(AuditAspect.class);
        });
    }

    @Test
    @DisplayName("缺条件不装配：没有事务管理器时不创建切面")
    void shouldNotAssembleAspectWithoutTransactionManager() {
        runner.withPropertyValues("lucidx.audit.enabled=true").run(context -> {
            assertThat(context).doesNotHaveBean(AuditAspect.class);
        });
    }

    @Test
    @DisplayName("开关关闭不装配：enabled=false 时所有审计 Bean 均不创建")
    void shouldBackOffWhenDisabled() {
        runner.withBean(PlatformTransactionManager.class, NoopTransactions::new)
            .withPropertyValues("lucidx.audit.enabled=false")
            .run(context -> {
                assertThat(context).doesNotHaveBean(AuditAspect.class);
                assertThat(context).doesNotHaveBean(AuditActorProvider.class);
                assertThat(context).doesNotHaveBean(AuditEventSink.class);
            });
    }

    @Test
    @DisplayName("业务 Bean 可覆盖默认实现：自定义发送源与主体提供者优先")
    void customBeansShouldOverrideDefaults() {
        List<AuditEvent> events = new ArrayList<>();
        AuditEventSink sink = events::add;
        AuditActorProvider actor = () -> AuditActor.unknown(8L);
        runner.withBean(PlatformTransactionManager.class, NoopTransactions::new)
            .withBean(AuditEventSink.class, () -> sink)
            .withBean(AuditActorProvider.class, () -> actor)
            .run(context -> {
                assertThat(context).hasSingleBean(AuditEventSink.class);
                assertThat(context).hasSingleBean(AuditActorProvider.class);
                assertThat(context.getBean(AuditEventSink.class)).isSameAs(sink);
                assertThat(context.getBean(AuditActorProvider.class)).isSameAs(actor);
            });
    }

    @Test
    void prefersDedicatedAuditTransportWhenMultipleBuilderBeansExist() {
        var dedicated = mock(WebClient.class);
        org.mockito.Mockito.when(dedicated.mutate()).thenReturn(WebClient.builder());

        transport("BFF")
            .withBean("ordinary", WebClient.Builder.class, WebClient::builder)
            .withBean("lxAuditWebClient", WebClient.class, () -> dedicated)
            .run(context -> {
                assertThat(context).hasSingleBean(AuditDelivery.class);
                org.mockito.Mockito.verify(dedicated).mutate();
            });
    }

    @Test
    @DisplayName("远端发送源仅按来源装配：BFF 使用反应式队列与中继，AUTH 额外提供同步发布器，SYSTEM 不装配远端发送")
    void transportShouldAssembleBySource() {
        transport("BFF").run(context -> {
            assertThat(context).hasSingleBean(ReactiveAuditQueue.class);
            assertThat(context).hasSingleBean(AuditDelivery.class);
            assertThat(context).hasSingleBean(AuditRelay.class);
            assertThat(context).doesNotHaveBean(SyncAuditPublisher.class);
        });

        transport("AUTH")
            .withBean(StringRedisTemplate.class, () -> mock(StringRedisTemplate.class))
            .run(context -> {
                assertThat(context).hasSingleBean(SyncAuditPublisher.class);
                assertThat(context).hasSingleBean(ReactiveAuditQueue.class);
                assertThat(context).hasSingleBean(AuditRelay.class);
            });

        transport("SYSTEM").run(context -> {
            assertThat(context).doesNotHaveBean(ReactiveAuditQueue.class);
            assertThat(context).doesNotHaveBean(AuditDelivery.class);
            assertThat(context).doesNotHaveBean(SyncAuditPublisher.class);
        });
    }

    @Test
    @DisplayName("存在多个 WebClient.Builder 时回退普通 Builder，避免启动注入歧义")
    void multipleWebClientBuildersShouldFallBackToPlainBuilder() {
        transport("BFF")
            .withBean("secondWebClientBuilder", WebClient.Builder.class, WebClient::builder)
            .run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context).hasSingleBean(AuditDelivery.class);
                assertThat(context).hasSingleBean(AuditRelay.class);
            });
    }

    static class NoopTransactions implements PlatformTransactionManager {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
        }

        @Override
        public void rollback(TransactionStatus status) {
        }
    }
}
