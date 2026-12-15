package com.lucidx.test.support.fixture.arch.good.infrastructure;

import com.lucidx.test.support.fixture.arch.good.domain.GoodDomain;

/**
 * 合规夹具：基础设施层实现领域定义的契约，只依赖领域层。
 */
public class GoodRepository {

    private final GoodDomain domain;

    public GoodRepository(GoodDomain domain) {
        this.domain = domain;
    }

    public String load() {
        return domain.value();
    }
}
