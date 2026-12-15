package com.lucidx.test.support.fixture.arch.bad.adapter;

import com.lucidx.test.support.fixture.arch.bad.infrastructure.BadRepository;

/**
 * 违规夹具：适配器绕过应用层直接依赖基础设施层。
 */
public class BadAdapter {

    private final BadRepository repository;

    public BadAdapter(BadRepository repository) {
        this.repository = repository;
    }

    public String handle() {
        return repository.load();
    }
}
