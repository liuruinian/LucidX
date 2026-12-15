package com.lucidx.test.support.fixture.arch.good.adapter;

import com.lucidx.test.support.fixture.arch.good.app.GoodAppService;

/**
 * 合规夹具：适配器只依赖应用层。
 */
public class GoodAdapter {

    private final GoodAppService appService;

    public GoodAdapter(GoodAppService appService) {
        this.appService = appService;
    }

    public String handle() {
        return appService.execute();
    }
}
