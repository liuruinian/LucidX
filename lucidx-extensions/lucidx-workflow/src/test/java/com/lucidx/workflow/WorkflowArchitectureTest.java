package com.lucidx.workflow;

import com.lucidx.test.support.arch.LxArchitectureRuleLibrary;
import com.lucidx.test.support.arch.LxProductionClassesOnly;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;

@AnalyzeClasses(packages = "com.lucidx", importOptions = LxProductionClassesOnly.class)
class WorkflowArchitectureTest {
	@ArchTest
	static final ArchTests frameworkRules = ArchTests.in(LxArchitectureRuleLibrary.class);
}
