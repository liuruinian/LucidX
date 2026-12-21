package com.lucidx.rule.infrastructure.mapper;
import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.lucidx.common.permission.DataScope;
import com.lucidx.rule.domain.RuleBook.Rule;

public interface RuleMapper {
    @DataScope("system:rule:design")
    @Insert("""
        insert into lx_rule_program (id, name, source, created_by, updated_by)
        values (#{rule.id}, #{rule.name}, #{rule.source}, #{actor}, #{actor})
        """)
    int publish(@Param("rule") Rule rule, @Param("actor") String actor);

    @DataScope("system:rule:list")
    @Select("select id, name, source from lx_rule_program order by id desc limit 100")
    List<Rule> list();

    @DataScope("system:rule:list")
    @Select("select count(*) from lx_rule_program where id = #{id}")
    int visible(@Param("id") long id);

    @DataScope("system:rule:execute")
    @Select("select id, name, source from lx_rule_program where id = #{id}")
    Rule executable(@Param("id") long id);
}
