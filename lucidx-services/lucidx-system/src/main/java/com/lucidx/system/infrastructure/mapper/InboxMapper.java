package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.lucidx.common.permission.DataScope;
import com.lucidx.system.domain.model.entity.InboxMessage;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface InboxMapper {
	@DataScope("system:notification:list")
	@Select("""
		<script>
		select id, subject, body, created_at, read_at from lx_notify_inbox
		where owner_user_id = #{recipient}
		<choose>
			<when test="orderBy == 'subject'">
				order by lower(subject) <if test="descending">desc</if><if test="!descending">asc</if>, id asc
			</when>
			<when test="orderBy == 'created_at'">
				order by created_at <if test="descending">desc</if><if test="!descending">asc</if>, id asc
			</when>
			<when test="orderBy == 'read_at'">
				order by read_at <if test="descending">desc</if><if test="!descending">asc</if>, id asc
			</when>
			<otherwise>order by id desc</otherwise>
		</choose>
		</script>
		""")
	IPage<InboxMessage> page(IPage<InboxMessage> page, @Param("recipient") long recipient,
			@Param("orderBy") String orderBy, @Param("descending") boolean descending);

	@DataScope("system:notification:read")
	@Update("""
		update lx_notify_inbox set read_at = coalesce(read_at, current_timestamp),
		\s\supdated_at = coalesce(read_at, current_timestamp), updated_by = #{actor}
		where id = #{id} and owner_user_id = #{recipient}
		""")
	int markRead(@Param("id") long id, @Param("recipient") long recipient, @Param("actor") String actor);
}
