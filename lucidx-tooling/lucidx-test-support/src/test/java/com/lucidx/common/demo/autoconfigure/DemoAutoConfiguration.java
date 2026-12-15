package com.lucidx.common.demo.autoconfigure;

/**
 * 合规夹具：自动装配类放在 {@code com.lucidx.common.*.autoconfigure} 下。
 */
public class DemoAutoConfiguration {

    public String marker() {
        return "ok";
    }
}
