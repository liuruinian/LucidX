package com.lucidx.test.support.fixture.autoconfig;

/**
 * 违规夹具：自动装配类落在业务可扫描的包下，{@code @Conditional*} 会失效。
 */
public class WrongAutoConfiguration {

    public String marker() {
        return "wrong";
    }
}
