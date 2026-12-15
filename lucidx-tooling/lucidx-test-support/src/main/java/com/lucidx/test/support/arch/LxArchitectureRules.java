package com.lucidx.test.support.arch;

import com.lucidx.common.tenant.TenantIgnore;
import com.tngtech.archunit.lang.ArchRule;

import java.util.List;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

/**
 * LucidX 架构守护规则集。
 *
 * <p>规则放在这里而不是各模块自己写，是为了保证「同一套规则、同一套措辞」——
 * 一旦每个服务各抄一份，三个月后就会有人悄悄放宽自己那一条。</p>
 *
 * <p>消费方式二选一：继承 {@link LxArchitectureTest}，或在模块自己的测试类里
 * 逐个 {@code @ArchTest} 引用本类的常量。</p>
 */
public final class LxArchitectureRules {

    private LxArchitectureRules() {
    }

    /**
     * COLA 分层单向：adapter → app → domain ← infrastructure。
     */
    public static final ArchRule LAYERING = layeredArchitecture()
            .consideringAllDependencies()
            .layer("Adapter").definedBy("..adapter..")
            .layer("App").definedBy("..app..")
            .layer("Domain").definedBy("..domain..")
            .layer("Infrastructure").definedBy("..infrastructure..")
            .whereLayer("Adapter").mayNotBeAccessedByAnyLayer()
            .whereLayer("App").mayOnlyBeAccessedByLayers("Adapter")
            .whereLayer("Domain").mayOnlyBeAccessedByLayers("App", "Infrastructure")
            .whereLayer("Infrastructure").mayOnlyBeAccessedByLayers("App", "Domain")
            .because("跨层直连会让领域逻辑漏进适配器，测试与替换成本都会翻倍")
            // 骨架阶段四层都还不存在，不能因为「没匹配到类」就把构建设红；一旦有类且违规仍然照常失败
            .allowEmptyShould(true);

    /**
     * 跨租户查询必须显式标注 {@link TenantIgnore}。
     *
     * <p>对应设计 2.9 的坑：漏标注时租户拦截器会追加当前租户条件，平台视图静默返回空集，
     * 而单租户场景下一切正常，功能测试几乎发现不了。</p>
     */
    public static final ArchRule CROSS_TENANT_QUERY_MUST_BE_ANNOTATED = methods()
            .that().areDeclaredInClassesThat().haveSimpleNameEndingWith("Mapper")
            .and().haveNameMatching("(listByTenant|selectAllCrossTenant|countCrossTenant).*")
            .should().beAnnotatedWith(TenantIgnore.class)
            .because("跨租户查询必须用 @TenantIgnore(CROSS_TENANT_QUERY) 显式声明，否则平台视图会静默返回空集")
            // 还没有 Mapper 的模块不应因此报错，出现违规方法时仍然拦截
            .allowEmptyShould(true);

    /**
     * 自动装配类必须物理隔离在 {@code com.lucidx.common.*.autoconfigure}。
     *
     * <p>一旦落进业务 {@code @ComponentScan} 能扫到的包，所有 {@code @Conditional*} 立即失效。</p>
     */
    public static final ArchRule AUTOCONFIGURE_CLASSES_MUST_BE_ISOLATED = classes()
            .that().haveSimpleNameEndingWith("AutoConfiguration")
            .should().resideInAPackage("com.lucidx.common..autoconfigure")
            .because("自动装配类被业务包扫描到，会让 @ConditionalOnMissingBean / enabled 开关全部失效")
            .allowEmptyShould(true);

    /**
     * common 层的无框架类型不得依赖 Web / ORM / 缓存框架（R6）。
     *
     * <p>只锁 {@code core / dto / tenant} 三个包：它们才是要被代码生成器、SDK、批处理复用的部分。
     * starter 的包（{@code com.lucidx.common.web} 等）本就应该依赖框架，一并锁上只会逼人放宽规则。
     * 三个模块的 Maven Enforcer 是同一约束的第二道防线。</p>
     */
    public static final ArchRule COMMON_MUST_STAY_FRAMEWORK_FREE = noClasses()
            .that().resideInAnyPackage(
                    "com.lucidx.common.core..",
                    "com.lucidx.common.dto..",
                    "com.lucidx.common.tenant..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework.web..",
                    "org.springframework.boot..",
                    "com.baomidou..",
                    "org.apache.ibatis..",
                    "org.redisson..",
                    "jakarta.servlet..")
            .because("common 要被代码生成器、SDK、批处理复用，拖入框架就失去复用价值（R6）");

    /**
     * 领域层不得依赖 Web 层。
     */
    public static final ArchRule DOMAIN_MUST_NOT_DEPEND_ON_WEB = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework.web..", "jakarta.servlet..")
            .because("领域层是唯一值得写单元测试的地方，不能被 Web 类型污染")
            .allowEmptyShould(true);

    /**
     * 全部规则，便于消费方一次性注册。
     */
    public static List<ArchRule> all() {
        return List.of(
                LAYERING,
                CROSS_TENANT_QUERY_MUST_BE_ANNOTATED,
                AUTOCONFIGURE_CLASSES_MUST_BE_ISOLATED,
                COMMON_MUST_STAY_FRAMEWORK_FREE,
                DOMAIN_MUST_NOT_DEPEND_ON_WEB);
    }
}
