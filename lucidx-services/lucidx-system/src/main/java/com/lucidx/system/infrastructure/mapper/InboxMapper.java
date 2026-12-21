package com.lucidx.system.infrastructure.mapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import com.lucidx.common.permission.DataScope;
import com.lucidx.system.domain.model.entity.InboxMessage;

public interface InboxMapper {
    @DataScope("system:notification:list")
    @Select("""
        select id, subject, body, created_at, read_at from lx_notify_inbox
        where owner_user_id = #{recipient} order by id desc
        """)
    IPage<InboxMessage> page(IPage<InboxMessage> page, @Param("recipient") long recipient);

    @DataScope("system:notification:read")
    @Update("""
        update lx_notify_inbox set read_at = coalesce(read_at, current_timestamp),
          updated_at = coalesce(read_at, current_timestamp), updated_by = #{actor}
        where id = #{id} and owner_user_id = #{recipient}
        """)
    int markRead(@Param("id") long id, @Param("recipient") long recipient, @Param("actor") String actor);
}
