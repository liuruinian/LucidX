package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.lucidx.common.permission.DataScope;
import com.lucidx.system.domain.model.entity.InboxMessage;
import com.lucidx.system.domain.model.entity.InboxSearch;
import com.lucidx.system.domain.model.entity.NotificationChannelStatus;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

public interface InboxMapper {
	@DataScope("system:notification:list")
	@Select("""
		<script>
		select id, subject, body, notification_type, created_at, read_at from lx_notify_inbox
		where owner_user_id = #{recipient}
		<if test="search.keyword != null and search.keyword != ''">
			and (lower(subject) like lower(concat('%', #{search.keyword}, '%'))
				or lower(body) like lower(concat('%', #{search.keyword}, '%')))
		</if>
		<if test="search.notificationType != null and search.notificationType != ''">
			and notification_type = #{search.notificationType}
		</if>
		<if test="search.readStatus == 'UNREAD'">
			and read_at is null
		</if>
		<if test="search.readStatus == 'READ'">
			and read_at is not null
		</if>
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
			@Param("search") InboxSearch search, @Param("orderBy") String orderBy,
			@Param("descending") boolean descending);

	@DataScope("system:notification:list")
	@Select("select count(*) from lx_notify_inbox where owner_user_id = #{recipient} and read_at is null")
	long unreadCount(@Param("recipient") long recipient);

	@DataScope("system:notification:list")
	@Select("""
		select distinct notification_type from lx_notify_inbox
		where owner_user_id = #{recipient} order by notification_type
		""")
	List<String> availableTypes(@Param("recipient") long recipient);

	@DataScope("system:notification:list")
	@Select("""
		with outbox as (
			select tenant_id, channel,
				count(*) filter(where state = 'READY') as ready,
				count(*) filter(where state = 'SENDING') as sending,
				count(*) filter(where state = 'DELIVERED') as delivered,
				count(*) filter(where state = 'DEAD') as dead
			from lx_notify_outbox
			where owner_user_id = #{recipient}
			group by tenant_id, channel
		), receipts as (
			select tenant_id, channel, max(delivered_at) as last_delivered_at
			from lx_notify_receipt
			where owner_user_id = #{recipient}
			group by tenant_id, channel
		)
		select v.channel,
			coalesce(o.ready, 0) as ready,
			coalesce(o.sending, 0) as sending,
			coalesce(o.delivered, 0) as delivered,
			coalesce(o.dead, 0) as dead,
			r.last_delivered_at
		from (values ('IN_APP'), ('SMTP'), ('WEBHOOK')) as v(channel)
		left join outbox o on o.channel = v.channel
		left join receipts r on r.channel = v.channel
		order by v.channel
		""")
	List<NotificationChannelStatus> channelStatuses(@Param("recipient") long recipient);

	@DataScope("system:notification:read")
	@Update("""
		update lx_notify_inbox set read_at = coalesce(read_at, current_timestamp),
		\s\supdated_at = coalesce(read_at, current_timestamp), updated_by = #{actor}
		where id = #{id} and owner_user_id = #{recipient}
		""")
	int markRead(@Param("id") long id, @Param("recipient") long recipient, @Param("actor") String actor);

	@DataScope("system:notification:read")
	@Update("""
		<script>
		update lx_notify_inbox set read_at = current_timestamp,
			updated_at = current_timestamp, updated_by = #{actor}
		where owner_user_id = #{recipient} and read_at is null
		and id in
		<foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
		</script>
		""")
	int markReadBatch(@Param("recipient") long recipient, @Param("actor") String actor,
			@Param("ids") List<Long> ids);

	@DataScope("system:notification:read")
	@Select("""
		select id from lx_notify_inbox
		where owner_user_id = #{recipient} and read_at is null
		order by id desc limit 1000
		""")
	List<Long> unreadIds(@Param("recipient") long recipient);
}
