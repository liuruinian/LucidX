package com.lucidx.integration.infrastructure.mapper;

import java.util.List;

import com.lucidx.common.permission.DataScope;
import com.lucidx.integration.domain.IntegrationGrants.Grant;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface IntegrationMapper {
	@DataScope("system:integration:connect")
	@Insert("""
		insert into lx_integration_grant (
		\s\sid, bind_id, bound_user_id, bind_version, label, channel, delivery_id, created_by, updated_by
		) values (
		\s\s#{grant.id}, #{grant.keyId}, #{grant.boundUserId}, #{grant.version}, #{grant.label},
		\s\s#{grant.channel}, cast(#{grant.deliveryId} as uuid), #{actor}, #{actor}
		)
		""")
	int issue(@Param("grant") Grant grant, @Param("actor") String actor);

	@DataScope("system:integration:list")
	@Select("""
		select id, bind_id, bound_user_id, bind_version, label, channel, cast(delivery_id as varchar)
		from lx_integration_grant order by id desc limit 100
		""")
	List<Grant> list();

	@DataScope("system:integration:revoke")
	@Delete("delete from lx_integration_grant where id = #{id}")
	int revoke(@Param("id") long id);
}
