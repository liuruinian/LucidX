package com.lucidx.test.support.arch;

import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * ArchUnit 规则库：集中登记全部框架规则，业务模块用一行 {@code ArchTests.in(...)} 引入。
 *
 * <p>为什么不直接继承一个写了 {@code @AnalyzeClasses} 的基类：ArchUnit 的
 * {@code @AnalyzeClasses} <b>不会被子类继承</b>，直接继承的结果是「测试类被发现、0 个用例执行」
 * 的静默失效（实测会打 {@code is not (meta-)annotated with @AnalyzeClasses} 警告）。
 * 因此这里只做规则库，{@code @AnalyzeClasses} 由各模块自己声明——顺便让每个模块
 * 能按自己的包范围控制导入体积。</p>
 *
 * <p>字段必须 {@code public static}：ArchUnit 通过反射读取，包级私有字段跨包不可见。</p>
 *
 * <p>消费模板：</p>
 *
 * <pre>{@code
 * @AnalyzeClasses(packages = "com.lucidx", importOptions = ImportOption.DoNotIncludeTests.class)
 * class SystemArchitectureTest {
 *
 *     @ArchTest
 *     static final ArchTests frameworkRules = ArchTests.in(LxArchitectureRuleLibrary.class);
 * }
 * }</pre>
 */
public final class LxArchitectureRuleLibrary {

    private LxArchitectureRuleLibrary() {
    }

    @ArchTest
    public static final ArchRule layering = LxArchitectureRules.LAYERING;

    @ArchTest
    public static final ArchRule crossTenantQueryMustBeAnnotated = LxArchitectureRules.CROSS_TENANT_QUERY_MUST_BE_ANNOTATED;

    @ArchTest
    public static final ArchRule autoconfigureClassesMustBeIsolated = LxArchitectureRules.AUTOCONFIGURE_CLASSES_MUST_BE_ISOLATED;

    @ArchTest
    public static final ArchRule commonMustStayFrameworkFree = LxArchitectureRules.COMMON_MUST_STAY_FRAMEWORK_FREE;

    @ArchTest
    public static final ArchRule domainMustNotDependOnWeb = LxArchitectureRules.DOMAIN_MUST_NOT_DEPEND_ON_WEB;
}
