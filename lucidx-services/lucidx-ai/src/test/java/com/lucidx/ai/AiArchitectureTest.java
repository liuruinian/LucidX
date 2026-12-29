package com.lucidx.ai;

import com.lucidx.test.support.arch.LxArchitectureRuleLibrary;
import com.lucidx.test.support.arch.LxProductionClassesOnly;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;

@AnalyzeClasses(packages = {"com.lucidx.ai", "com.lucidx.common"},
	importOptions = LxProductionClassesOnly.class)
class AiArchitectureTest {
	@ArchTest
	static final ArchTests frameworkRules = ArchTests.in(LxArchitectureRuleLibrary.class);
}
