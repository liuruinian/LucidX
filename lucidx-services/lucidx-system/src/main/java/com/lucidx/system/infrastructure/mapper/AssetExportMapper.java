package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import com.lucidx.common.permission.DataScope;
import com.lucidx.system.infrastructure.dataobject.AssetDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface AssetExportMapper {
	@DataScope("system:asset:list")
	@Select("select id from lx_demo_asset where id > #{after} order by id limit #{limit}")
	List<Long> listedAfter(@Param("after") long after, @Param("limit") int limit);

	@DataScope("system:asset:export")
	@Select("""
		<script>
		\s\sselect * from lx_demo_asset where id in
		\s\s<foreach item="id" collection="ids" open="(" separator="," close=")">
		\s\s\s\s#{id}
		\s\s</foreach>
		\s\sorder by id
		</script>
		""")
	List<AssetDO> exportable(@Param("ids") List<Long> ids);
}
