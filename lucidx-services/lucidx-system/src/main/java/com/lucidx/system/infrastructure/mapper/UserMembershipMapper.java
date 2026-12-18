package com.lucidx.system.infrastructure.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/**
 * 租户列及过滤交给真实拦截器；主体必须先在当前租户内锁定。
 */
@Mapper
public interface UserMembershipMapper {
    @Select("select id from lx_sys_user where id = #{id} for update")
    Long lockUser(@Param("id") long userId);

    @Select("select department_id from lx_sys_user_department where user_id = #{id} order by department_id")
    List<Long> departments(@Param("id") long userId);

    @Select("select department_id from lx_sys_user_department where user_id = #{id} and is_primary = true")
    Long primaryDepartment(@Param("id") long userId);

    @Select("select post_id from lx_sys_user_post where user_id = #{id} order by post_id")
    List<Long> posts(@Param("id") long userId);

    @Delete("delete from lx_sys_user_department where user_id = #{id}")
    void clearDepartments(@Param("id") long userId);

    @Delete("delete from lx_sys_user_post where user_id = #{id}")
    void clearPosts(@Param("id") long userId);

    @Insert("insert into lx_sys_user_department(user_id, department_id, is_primary) values(#{userId}, #{departmentId}, #{primary})")
    void insertDepartment(@Param("userId") long userId, @Param("departmentId") long departmentId,
                          @Param("primary") boolean primary);

    @Insert("insert into lx_sys_user_post(user_id, post_id) values(#{userId}, #{postId})")
    void insertPost(@Param("userId") long userId, @Param("postId") long postId);

    @Select("""
        <script>
        select m.user_id, d.id as department_id, d.department_name from lx_sys_user_department m
        join lx_sys_department d on d.id = m.department_id
        where m.is_primary = true and m.user_id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<PrimaryRow> primarySummaries(@Param("ids") Collection<Long> userIds);

    @Select("""
        <script>
        select m.user_id, p.post_name from lx_sys_user_post m join lx_sys_post p on p.id = m.post_id
        where m.user_id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        order by p.sort_no, p.id
        </script>
        """)
    List<PostRow> postSummaries(@Param("ids") Collection<Long> userIds);

    record PrimaryRow(Long userId, Long departmentId, String departmentName) {
    }

    record PostRow(Long userId, String postName) {
    }
}
