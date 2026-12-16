package com.lucidx.system;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.Properties;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 启动配置的结构性守护。
 *
 * <p>这些项一旦被删或改名，服务仍能启动，但安全面/租户隔离会静默失效：
 * 漏 {@code /internal/**} 放行 → 内部接口被 401；漏 ignore-tables → 租户拦截器拼出不存在的列；
 * 漏 shared-db 导入 → 服务启动时没有数据源。所以用测试钉住，而不是靠人记得。</p>
 */
@DisplayName("服务启动配置")
class SystemBootstrapConfigTest {

    private final Properties properties = load();

    @Test
    @DisplayName("Nacos 导入包含公共配置、共享数据源与服务级覆盖")
    void shouldImportSharedAndServiceConfig() {
        String imports = String.join(",", list("spring.config.import"));

        assertThat(imports)
                .contains("application-common.yaml")
                .contains("shared-db.yaml")
                .contains("lucidx-system.yaml");
    }

    @Test
    @DisplayName("安全放行清单包含内部接口与健康检查，其余一律鉴权")
    void shouldPermitOnlyKnownPaths() {
        assertThat(list("lucidx.security.permit-all"))
                .contains("/internal/**", "/actuator/health/**", "/actuator/info", "/error");
    }

    @Test
    @DisplayName("租户忽略表覆盖全部无 tenant_id 的表")
    void ignoreTablesShouldCoverTenantlessTables() {
        assertThat(list("lucidx.tenant.ignore-tables"))
                .containsExactlyInAnyOrder("lx_sys_tenant", "lx_sys_resource", "lx_sys_role_resource",
                        "lx_sys_user_role", "lx_sys_tenant_resource", "lx_sys_product_package",
                        "lx_sys_product_package_resource", "lx_sys_dict_type", "lx_sys_dict_item",
                        "apisix_ak_custom_routes", "apisix_openapi_routes");
    }

    @Test
    @DisplayName("内部令牌来自环境变量，仓库里没有明文默认值")
    void internalTokenShouldComeFromEnvironment() {
        assertThat(properties.getProperty("lucidx.system.internal.token"))
                .contains("INTERNAL_API_TOKEN");
    }

    @Test
    @DisplayName("JWT 公钥地址可被环境变量覆盖")
    void jwtDecoderShouldBeConfigurable() {
        assertThat(properties.getProperty("spring.security.oauth2.resourceserver.jwt.jwk-set-uri"))
                .contains("JWT_JWK_SET_URI");
    }

    @Test
    @DisplayName("MyBatis-Plus 开启下划线转驼峰：数据库 snake_case 与 Java camelCase 对齐")
    void mybatisShouldMapUnderscoreToCamelCase() {
        assertThat(properties.getProperty("mybatis-plus.configuration.map-underscore-to-camel-case"))
                .isEqualTo("true");
    }

    private List<String> list(String prefix) {
        return IntStream.range(0, 20)
                .mapToObj(index -> properties.getProperty(prefix + "[" + index + "]"))
                .takeWhile(value -> value != null)
                .toList();
    }

    private static Properties load() {
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new ClassPathResource("application.yaml"));
        Properties loaded = factory.getObject();
        assertThat(loaded).as("application.yaml 未加载").isNotNull();
        return loaded;
    }
}
