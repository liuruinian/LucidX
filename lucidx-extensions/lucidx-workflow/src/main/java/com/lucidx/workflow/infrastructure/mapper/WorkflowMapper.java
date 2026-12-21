package com.lucidx.workflow.infrastructure.mapper;
import java.util.List;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.lucidx.common.permission.DataScope;
import com.lucidx.workflow.domain.WorkflowDesigns.Design;

public interface WorkflowMapper {
    @Select("""
        <script>
          select count(*) from lx_sys_user where status = 'ACTIVE' and id in
          <foreach collection="reviewers" item="reviewer" open="(" separator="," close=")">
            #{reviewer}
          </foreach>
        </script>
        """)
    int countActive(@Param("reviewers") List<Long> reviewers);

    @DataScope("system:workflow:design")
    @Insert("""
        insert into lx_workflow_design (id, name, definition_id, step_count, created_by, updated_by)
        values (#{design.id}, #{design.name}, #{design.definitionId}, #{design.stepCount}, #{actor}, #{actor})
        """)
    int insert(@Param("design") Design design, @Param("actor") String actor);

    @DataScope("system:workflow:list")
    @Select("select id, name, definition_id, step_count from lx_workflow_design order by id desc limit 100")
    List<Design> list();

    @DataScope("system:workflow:list")
    @Select("select definition_id from lx_workflow_design where id = #{id}")
    String readable(@Param("id") long id);

    @DataScope("system:workflow:start")
    @Select("select count(*) from lx_workflow_design where id = #{id}")
    int allowed(@Param("id") long id);
}
