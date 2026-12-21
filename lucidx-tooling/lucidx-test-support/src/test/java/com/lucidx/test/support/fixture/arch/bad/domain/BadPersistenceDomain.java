package com.lucidx.test.support.fixture.arch.bad.domain;

import org.springframework.jdbc.core.JdbcTemplate;

/** 为领域层直接依赖持久化框架提供反例。 */
public record BadPersistenceDomain(JdbcTemplate database) {
}
