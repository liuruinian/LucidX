package com.lucidx.common.core.fixture;

import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * 专用于验证 common 纯净规则，不进入生产制品。
 */
public final class BadFrameworkCommon {

    public Class<?> forbiddenFrameworkType() {
        return ApplicationContextRunner.class;
    }
}
