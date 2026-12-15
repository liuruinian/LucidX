package com.lucidx.test.support.fixture.arch.good.app;

import com.lucidx.test.support.fixture.arch.good.domain.GoodDomain;

/**
 * 合规夹具：应用层依赖领域层。
 */
public class GoodAppService {

    private final GoodDomain domain;

    public GoodAppService(GoodDomain domain) {
        this.domain = domain;
    }

    public String execute() {
        return domain.value();
    }
}
