package com.lucidx.test.support.container;

import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 全进程复用的 PostgreSQL 16 容器。
 *
 * <p>为什么自己做单例而不是每个测试类 {@code @Container}：Spring 上下文会被测试框架缓存，
 * 容器却按测试类重建，两者生命周期不一致时会出现「上下文还活着、数据库已销毁」的诡异失败。
 * 这里让容器与 JVM 同生命周期，Spring 上下文缓存才有意义。</p>
 *
 * <p>镜像优先级：{@code -Dlucidx.testcontainers.image} &gt; 环境变量 {@code LUCIDX_PG_IMAGE} &gt;
 * {@code postgres:16-alpine}。本机 Docker Hub 直连超时时，指向镜像站前缀即可。</p>
 *
 * <p>注意：容器在首次 {@link #get()} 时才启动，未使用 Testcontainers 的模块不会因为引入本类而拖慢构建。</p>
 */
public final class LxPostgresContainer {

    /** 默认镜像，与本地 compose 保持一致 */
    public static final String DEFAULT_IMAGE = "postgres:16-alpine";

    private static final String IMAGE_PROPERTY = "lucidx.testcontainers.image";
    private static final String IMAGE_ENV = "LUCIDX_PG_IMAGE";

    private static final String DATABASE = "lucidx_test";
    private static final String USERNAME = "lucidx";
    private static final String PASSWORD = "lucidx";

    private static volatile PostgreSQLContainer<?> instance;

    private LxPostgresContainer() {
    }

    public static PostgreSQLContainer<?> get() {
        PostgreSQLContainer<?> local = instance;
        if (local == null) {
            synchronized (LxPostgresContainer.class) {
                local = instance;
                if (local == null) {
                    local = createContainer();
                    local.start();
                    instance = local;
                    Runtime.getRuntime().addShutdownHook(new Thread(local::stop, "lx-postgres-stop"));
                }
            }
        }
        return local;
    }

    public static boolean isRunning() {
        PostgreSQLContainer<?> local = instance;
        return local != null && local.isRunning();
    }

    public static String jdbcUrl() {
        return get().getJdbcUrl();
    }

    public static String username() {
        return get().getUsername();
    }

    public static String password() {
        return get().getPassword();
    }

    /**
     * 解析实际使用的镜像，供日志与失败排查使用。
     */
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

    static DockerImageName resolveDockerImageName() {
        return DockerImageName.parse(resolveImage()).asCompatibleSubstituteFor("postgres");
    }

    private static PostgreSQLContainer<?> createContainer() {
        // 测试库只做功能验证，关掉 fsync 等刷盘参数可显著缩短建库时间
        return new PostgreSQLContainer<>(resolveDockerImageName())
                .withDatabaseName(DATABASE)
                .withUsername(USERNAME)
                .withPassword(PASSWORD)
                .withCommand(
                        "postgres",
                        "-c", "fsync=off",
                        "-c", "synchronous_commit=off",
                        "-c", "full_page_writes=off");
    }
}
