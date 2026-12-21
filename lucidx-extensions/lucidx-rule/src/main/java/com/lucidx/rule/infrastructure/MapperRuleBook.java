package com.lucidx.rule.infrastructure;
import java.util.List;
import java.util.Optional;

import com.lucidx.rule.domain.RuleBook;
import com.lucidx.rule.infrastructure.mapper.RuleMapper;

public class MapperRuleBook implements RuleBook {
    private final RuleMapper mapper;

    public MapperRuleBook(RuleMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public void publish(Rule rule, long userId) {
        if (mapper.publish(rule, Long.toString(userId)) != 1) {
            throw new IllegalStateException("规则写入失败");
        }
    }

    @Override
    public List<Rule> list() {
        return mapper.list();
    }

    @Override
    public Optional<Rule> executable(long id) {
        if (mapper.visible(id) != 1) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.executable(id));
    }
}
