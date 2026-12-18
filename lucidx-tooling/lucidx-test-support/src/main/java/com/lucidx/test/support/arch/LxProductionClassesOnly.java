package com.lucidx.test.support.arch;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.core.importer.Location;

/**
 * 兼容可配置 Maven 输出目录，负向测试夹具不能进入生产架构扫描。
 */
public final class LxProductionClassesOnly implements ImportOption {
    private final ImportOption conventional = new ImportOption.DoNotIncludeTests();

    @Override
    public boolean includes(Location location) {
        return conventional.includes(location) && !location.contains("/test-classes/");
    }
}
