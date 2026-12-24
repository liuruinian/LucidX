package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import com.lucidx.common.permission.DataScope;
import com.lucidx.system.domain.model.entity.NotificationPreference;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 当前用户的通知偏好。 */
public interface NotificationPreferenceMapper {
	@DataScope("system:notification:read")
	@Select("""
		select channel, notification_type, enabled from lx_notify_preference
		where owner_user_id = #{recipient}
		order by channel, notification_type
		""")
	List<NotificationPreference> selectAll(@Param("recipient") long recipient);

	@DataScope("system:notification:read")
	@Insert("""
		insert into lx_notify_preference
			(owner_user_id, channel, notification_type, enabled, created_by, updated_by)
		values (#{recipient}, #{preference.channel}, #{preference.notificationType},
			#{preference.enabled}, #{actor}, #{actor})
		on conflict (tenant_id, owner_user_id, channel, notification_type)
		do update set enabled = excluded.enabled, updated_by = excluded.updated_by, updated_at = now()
		""")
	int upsert(@Param("recipient") long recipient,
		@Param("preference") NotificationPreference preference, @Param("actor") String actor);
}
