package com.lucidx.system;

import com.lucidx.test.support.arch.LxArchitectureRuleLibrary;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;

/**
 * 系统服务的架构守护入口：一行 {@code ArchTests.in(...)} 引入框架统一规则，不自己抄一份。
 *
 * <p>当前服务还是最小壳，规则处于「无匹配即通过」状态；S3 补上 COLA 四层后，
 * 这里的失败才是真正的分层违规。</p>
 */
@AnalyzeClasses(packages = "com.lucidx", importOptions = ImportOption.DoNotIncludeTests.class)
class SystemArchitectureTest {

    @ArchTest
    static final ArchTests frameworkRules = ArchTests.in(LxArchitectureRuleLibrary.class);
}
