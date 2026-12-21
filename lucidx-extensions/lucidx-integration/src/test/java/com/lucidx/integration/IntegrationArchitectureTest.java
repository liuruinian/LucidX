package com.lucidx.integration;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;

import com.lucidx.test.support.arch.LxArchitectureRuleLibrary;
import com.lucidx.test.support.arch.LxProductionClassesOnly;

@AnalyzeClasses(packages = "com.lucidx", importOptions = LxProductionClassesOnly.class)
class IntegrationArchitectureTest {
    @ArchTest
    static final ArchTests frameworkRules = ArchTests.in(LxArchitectureRuleLibrary.class);
}
