package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.domain.model.entity.OrganizationReference;
import com.lucidx.system.infrastructure.dataobject.PostDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface PostMapper extends BaseMapper<PostDO> {
    @Select("select '岗位' as kind, id, post_name as name from lx_sys_post "
        + "where organization_id = #{id} order by sort_no, id limit 20")
    List<OrganizationReference> organizationReferences(@Param("id") long organizationId);

    @Select("select '用户' as kind, u.id, u.username as name from lx_sys_user_post m "
        + "join lx_sys_user u on u.id = m.user_id where m.post_id = #{id} order by u.id limit 20")
    List<OrganizationReference> userReferences(@Param("id") long postId);
}
