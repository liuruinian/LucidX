package com.lucidx.test.support.fixture.arch.bad.domain;

import org.springframework.web.client.RestTemplate;

/**
 * 专用于验证领域层不能依赖 Web 类型。
 */
public final class BadWebDomain {

    public Class<?> forbiddenWebType() {
        return RestTemplate.class;
    }
}
