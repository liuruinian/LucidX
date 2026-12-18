package com.lucidx.test.support.container;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@DisplayName("PostgreSQL 镜像解析与镜像站兼容，不启动 Docker")
class LxContainerImageTest {

    private static final String KEY = "lucidx.testcontainers.image";
    private String original;

    @BeforeEach
    void preserveProperty() {
        original = System.getProperty(KEY);
    }

    @AfterEach
    void restoreProperty() {
        if (original == null) {
            System.clearProperty(KEY);
        } else {
            System.setProperty(KEY, original);
        }
    }

    @Test
    @DisplayName("系统属性优先且去除首尾空白")
    void explicitImageShouldHavePriority() {
        System.setProperty(KEY, " postgres:16-alpine ");

        assertThat(LxPostgresContainer.resolveImage()).isEqualTo("postgres:16-alpine");
    }

    @Test
    @DisplayName("镜像站前缀可作为 PostgreSQL 兼容镜像")
    void mirroredImageShouldBeCompatible() {
        System.setProperty(KEY, "docker.xuanyuan.run/postgres:16-alpine");
        DockerImageName image = LxPostgresContainer.resolveDockerImageName();

        assertThat(image.asCanonicalNameString()).isEqualTo("docker.xuanyuan.run/postgres:16-alpine");
        assertThatCode(() -> image.assertCompatibleWith(DockerImageName.parse("postgres")))
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("空属性回落到环境变量或官方默认镜像")
    void blankPropertyShouldUseFallback() {
        System.setProperty(KEY, " ");
        String environment = System.getenv("LUCIDX_PG_IMAGE");
        String expected = environment != null && !environment.isBlank()
            ? environment.trim() : LxPostgresContainer.DEFAULT_IMAGE;

        assertThat(LxPostgresContainer.resolveImage()).isEqualTo(expected);
    }
}
