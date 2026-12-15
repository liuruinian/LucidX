package com.lucidx.test.support.fixture.arch.bad.infrastructure;

/**
 * 违规夹具的另一端：被适配器直接依赖的基础设施类。
 */
public class BadRepository {

    public String load() {
        return "bad";
    }
}
