package com.lucidx.common.gateway.autoconfigure;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.ssl.SslAutoConfiguration;
import org.springframework.boot.autoconfigure.web.reactive.WebFluxAutoConfiguration;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.cloud.gateway.event.RefreshRoutesEvent;
import org.springframework.cloud.gateway.handler.predicate.PredicateDefinition;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionRepository;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.config.GatewayAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 路由热刷新验收：模拟 Nacos 版 {@link RouteDefinitionRepository} 更新 + {@link RefreshRoutesEvent}，
 * 断言 {@link RouteLocator} 立即使用新定义。
 *
 * <p>为什么不用 {@code spring.cloud.gateway.routes} 做这个验证：属性绑定的
 * {@code GatewayProperties} 只在启动时读一次，它本身不支持热更新；真实链路里 Nacos 是通过
 * {@code RouteDefinitionRepository} 提供定义再由 {@code RefreshRoutesEvent} 触发的。</p>
 */
@DisplayName("网关路由热刷新")
class LxGatewayRouteRefreshTest {

    private final ReactiveWebApplicationContextRunner runner = new ReactiveWebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    SslAutoConfiguration.class,
                    WebFluxAutoConfiguration.class,
                    GatewayAutoConfiguration.class,
                    LxGatewayAutoConfiguration.class))
            .withPropertyValues("spring.cloud.gateway.server.webflux.routes=")
            .withUserConfiguration(TestRouteRepositoryConfiguration.class);

    @Test
    @DisplayName("Repository 更新并发布 RefreshRoutesEvent 后，RouteLocator 使用新 URI")
    void routesShouldRefreshAfterRepositoryUpdate() {
        InMemoryRouteDefinitionRepository repository = TestRouteRepositoryConfiguration.REPOSITORY;
        repository.save(Mono.just(definition("demo-service", "http://localhost:18081"))).block();

        runner.run(context -> {
            assertThat(context).hasNotFailed();
            RouteLocator routeLocator = context.getBean(RouteLocator.class);

            assertThat(routeUris(routeLocator)).containsExactly("http://localhost:18081");

            // 模拟 Nacos 配置变更：仓储内容变化 + 发布刷新事件
            repository.save(Mono.just(definition("demo-service", "http://localhost:28081"))).block();
            context.publishEvent(new RefreshRoutesEvent(context));

            assertThat(routeUris(routeLocator))
                    .as("发布 RefreshRoutesEvent 后必须立即使用新路由定义")
                    .containsExactly("http://localhost:28081");
        });
    }

    private List<String> routeUris(RouteLocator routeLocator) {
        return routeLocator.getRoutes()
                .map(Route::getUri)
                .map(URI::toString)
                .collectList()
                .block();
    }

    private RouteDefinition definition(String id, String uri) {
        RouteDefinition definition = new RouteDefinition();
        definition.setId(id);
        definition.setUri(URI.create(uri));
        PredicateDefinition predicate = new PredicateDefinition();
        predicate.setName("Path");
        predicate.setArgs(Map.of("pattern", "/demo/**"));
        definition.setPredicates(List.of(predicate));
        return definition;
    }

    @Configuration(proxyBeanMethods = false)
    static class TestRouteRepositoryConfiguration {

        static final InMemoryRouteDefinitionRepository REPOSITORY = new InMemoryRouteDefinitionRepository();

        @Bean
        RouteDefinitionRepository testRouteDefinitionRepository() {
            return REPOSITORY;
        }
    }

    /**
     * 内存版路由仓储，行为对齐 Nacos 实现：保存后可立即读出。
     */
    static class InMemoryRouteDefinitionRepository implements RouteDefinitionRepository {

        private final ConcurrentHashMap<String, RouteDefinition> definitions = new ConcurrentHashMap<>();

        @Override
        public Flux<RouteDefinition> getRouteDefinitions() {
            return Flux.fromIterable(definitions.values());
        }

        @Override
        public Mono<Void> save(Mono<RouteDefinition> route) {
            return route.doOnNext(definition -> definitions.put(definition.getId(), definition)).then();
        }

        @Override
        public Mono<Void> delete(Mono<String> routeId) {
            return routeId.doOnNext(definitions::remove).then();
        }
    }
}
