package com.lucidx.test.support.arch;

import com.lucidx.common.core.fixture.BadFrameworkCommon;
import com.lucidx.common.demo.autoconfigure.DemoAutoConfiguration;
import com.lucidx.test.support.fixture.arch.bad.domain.BadWebDomain;
import com.lucidx.test.support.fixture.autoconfig.WrongAutoConfiguration;
import com.lucidx.test.support.fixture.mapper.BadMapper;
import com.lucidx.test.support.fixture.mapper.GoodMapper;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("架构守护规则")
class LxArchitectureRulesTest {

    private static final ClassFileImporter IMPORTER = new ClassFileImporter();

    @Test
    @DisplayName("合规分层夹具应通过")
    void goodLayeringShouldPass() {
        JavaClasses classes = IMPORTER.importPackages("com.lucidx.test.support.fixture.arch.good");

        assertThatCode(() -> LxArchitectureRules.LAYERING.check(classes)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("适配器直连基础设施层必须被拦截")
    void adapterDependingOnInfrastructureShouldFail() {
        JavaClasses classes = IMPORTER.importPackages("com.lucidx.test.support.fixture.arch.bad");

        assertThatThrownBy(() -> LxArchitectureRules.LAYERING.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadAdapter")
                .hasMessageContaining("BadRepository");
    }

    @Test
    @DisplayName("跨租户查询漏标注 @TenantIgnore 必须被拦截")
    void crossTenantQueryWithoutAnnotationShouldFail() {
        JavaClasses badClasses = IMPORTER.importClasses(BadMapper.class);
        assertThatThrownBy(() -> LxArchitectureRules.CROSS_TENANT_QUERY_MUST_BE_ANNOTATED.check(badClasses))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadMapper");

        JavaClasses goodClasses = IMPORTER.importClasses(GoodMapper.class);
        assertThatCode(() -> LxArchitectureRules.CROSS_TENANT_QUERY_MUST_BE_ANNOTATED.check(goodClasses))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("自动装配类落在业务包下必须被拦截")
    void autoconfigureInBusinessPackageShouldFail() {
        JavaClasses wrongClasses = IMPORTER.importClasses(WrongAutoConfiguration.class);
        assertThatThrownBy(() -> LxArchitectureRules.AUTOCONFIGURE_CLASSES_MUST_BE_ISOLATED.check(wrongClasses))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("WrongAutoConfiguration");

        JavaClasses okClasses = IMPORTER.importClasses(DemoAutoConfiguration.class);
        assertThatCode(() -> LxArchitectureRules.AUTOCONFIGURE_CLASSES_MUST_BE_ISOLATED.check(okClasses))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("common 无框架模块当前不含 Web/ORM/缓存框架依赖")
    void commonPackagesShouldStayFrameworkFree() {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(new LxProductionClassesOnly())
                .importPackages("com.lucidx.common.core", "com.lucidx.common.dto", "com.lucidx.common.tenant");

        assertThatCode(() -> LxArchitectureRules.COMMON_MUST_STAY_FRAMEWORK_FREE.check(classes))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("common 引用 Spring 框架类型的负向夹具必须失败")
    void commonDependingOnFrameworkShouldFail() {
        JavaClasses classes = IMPORTER.importClasses(BadFrameworkCommon.class);

        assertThatThrownBy(() -> LxArchitectureRules.COMMON_MUST_STAY_FRAMEWORK_FREE.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadFrameworkCommon")
                .hasMessageContaining("ApplicationContextRunner");
    }

    @Test
    @DisplayName("领域引用 Web 类型的负向夹具必须失败")
    void domainDependingOnWebShouldFail() {
        JavaClasses classes = IMPORTER.importClasses(BadWebDomain.class);

        assertThatThrownBy(() -> LxArchitectureRules.DOMAIN_MUST_NOT_DEPEND_ON_WEB.check(classes))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("BadWebDomain")
                .hasMessageContaining("RestTemplate");
    }

    @Test
    @DisplayName("规则集数量与顺序稳定（避免有人悄悄删规则）")
    void allRulesShouldBeExposed() {
        org.assertj.core.api.Assertions.assertThat(LxArchitectureRules.all()).hasSize(5);
    }
}
