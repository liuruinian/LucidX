package com.lucidx.test.support.container;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * 全进程复用的 Redis 容器（单实例即可：分布式锁与缓存语义不依赖 cluster）。
 *
 * <p>用 {@link GenericContainer} 而不是厂商专用容器类：Redis 没有官方 testcontainers 模块，
 * 通用容器少一个依赖，行为也更透明。</p>
 *
 * <p>镜像优先级：{@code -Dlucidx.redis.image} &gt; 环境变量 {@code LUCIDX_REDIS_IMAGE} &gt;
 * {@code redis:7.4-alpine}。</p>
 */
public final class LxRedisContainer {

    public static final String DEFAULT_IMAGE = "redis:7.4-alpine";

    /**
     * Redis 默认端口
     */
    public static final int REDIS_PORT = 6379;

    private static final String IMAGE_PROPERTY = "lucidx.redis.image";
    private static final String IMAGE_ENV = "LUCIDX_REDIS_IMAGE";

    private static volatile GenericContainer<?> instance;

    private LxRedisContainer() {
    }

    public static GenericContainer<?> get() {
        GenericContainer<?> local = instance;
        if (local == null) {
            synchronized (LxRedisContainer.class) {
                local = instance;
                if (local == null) {
                    local = new GenericContainer<>(DockerImageName.parse(resolveImage()))
                        .withExposedPorts(REDIS_PORT)
                        .waitingFor(Wait.forLogMessage(".*Ready to accept connections.*", 1));
                    local.start();
                    instance = local;
                    Runtime.getRuntime().addShutdownHook(new Thread(local::stop, "lx-redis-stop"));
                }
            }
        }
        return local;
    }

    public static boolean isRunning() {
        GenericContainer<?> local = instance;
        return local != null && local.isRunning();
    }

    public static String host() {
        return get().getHost();
    }

    public static int port() {
        return get().getMappedPort(REDIS_PORT);
    }

    public static String address() {
        return "redis://" + host() + ":" + port();
    }

    public static String resolveImage() {
        String fromProperty = System.getProperty(IMAGE_PROPERTY);
        if (fromProperty != null && !fromProperty.isBlank()) {
            return fromProperty.trim();
        }
        String fromEnv = System.getenv(IMAGE_ENV);
        if (fromEnv != null && !fromEnv.isBlank()) {
            return fromEnv.trim();
        }
        return DEFAULT_IMAGE;
    }
}
