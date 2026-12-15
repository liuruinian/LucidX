package com.lucidx.common.redis.autoconfigure;

import com.lucidx.common.redis.lock.LxLock;
import com.lucidx.common.redis.serializer.TenantAwareKeySerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@DisplayName("redis starter 自动装配四件套")
class LxRedisAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(LxRedisAutoConfiguration.class))
            .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
            .withBean(RedissonClient.class, () -> mock(RedissonClient.class));

    @Test
    @DisplayName("有连接工厂与 Redisson 时装配模板与锁，key 侧带租户前缀")
    void shouldAssembleTemplateAndLock() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasBean(LxRedisAutoConfiguration.TEMPLATE_BEAN_NAME);
            assertThat(context).hasSingleBean(LxLock.class);

            RedisTemplate<?, ?> template =
                    (RedisTemplate<?, ?>) context.getBean(LxRedisAutoConfiguration.TEMPLATE_BEAN_NAME);
            assertThat(template.getKeySerializer()).isInstanceOf(TenantAwareKeySerializer.class);
        });
    }

    @Test
    @DisplayName("缺少 Redisson 类时整体不装配（条件守门生效）")
    void shouldNotAssembleWithoutRedisson() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(LxRedisAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader(RedissonClient.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(LxLock.class);
                    assertThat(context).doesNotHaveBean(LxRedisAutoConfiguration.TEMPLATE_BEAN_NAME);
                });
    }

    @Test
    @DisplayName("enabled=false 时整体不装配")
    void shouldNotAssembleWhenDisabled() {
        runner.withPropertyValues("lucidx.redis.enabled=false")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(LxLock.class);
                    assertThat(context).doesNotHaveBean(LxRedisAutoConfiguration.TEMPLATE_BEAN_NAME);
                });
    }

    @Test
    @DisplayName("业务自定义模板可覆盖默认实现")
    void shouldBackOffWhenUserProvidesTemplate() {
        RedisTemplate<String, Object> custom = new RedisTemplate<>();
        // RedisTemplate 是 InitializingBean，没有 ConnectionFactory 会在上下文启动时直接报错
        custom.setConnectionFactory(mock(RedisConnectionFactory.class));
        custom.afterPropertiesSet();

        runner.withBean(LxRedisAutoConfiguration.TEMPLATE_BEAN_NAME, RedisTemplate.class, () -> custom)
                .run(context -> assertThat(context.getBean(LxRedisAutoConfiguration.TEMPLATE_BEAN_NAME))
                        .isSameAs(custom));
    }
}
