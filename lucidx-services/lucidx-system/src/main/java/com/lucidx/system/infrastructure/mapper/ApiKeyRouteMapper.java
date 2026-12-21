package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * API-Key 授权关系表 Mapper（无租户列，调用前由 Gateway 校验 bind 归属当前租户）。
 */
public interface ApiKeyRouteMapper {

	@Select("select route_id from apisix_ak_custom_routes where bind_id = #{bindId} order by route_id")
	List<Long> selectRouteIds(@Param("bindId") long bindId);

	@Delete("delete from apisix_ak_custom_routes where bind_id = #{bindId}")
	int deleteByBindId(@Param("bindId") long bindId);

	@Delete("delete from apisix_ak_custom_routes where route_id = #{routeId}")
	int deleteByRouteId(@Param("routeId") long routeId);

	@Insert("""
		<script>
		insert into apisix_ak_custom_routes (bind_id, route_id) values
		<foreach collection="routeIds" item="route" separator=",">
			(#{bindId}, #{route})
		</foreach>
		</script>
		""")
	int insertBatch(@Param("bindId") long bindId, @Param("routeIds") List<Long> routeIds);

}
