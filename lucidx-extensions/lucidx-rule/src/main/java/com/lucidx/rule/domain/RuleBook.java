package com.lucidx.rule.domain;
import java.util.List;
import java.util.Optional;

public interface RuleBook {
    void publish(Rule rule, long userId);

    List<Rule> list();

    Optional<Rule> executable(long id);

    record Rule(
        long id,
        String name,
        String source
    ) {
    }
}
