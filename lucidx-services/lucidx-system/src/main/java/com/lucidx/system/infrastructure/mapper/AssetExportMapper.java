package com.lucidx.system.infrastructure.mapper;
import java.util.List;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.lucidx.common.permission.DataScope;
import com.lucidx.system.infrastructure.dataobject.AssetDO;

public interface AssetExportMapper {
    @DataScope("system:asset:list")
    @Select("select id from lx_demo_asset where id > #{after} order by id limit #{limit}")
    List<Long> listedAfter(@Param("after") long after, @Param("limit") int limit);

    @DataScope("system:asset:export")
    @Select("""
        <script>
          select * from lx_demo_asset where id in
          <foreach item="id" collection="ids" open="(" separator="," close=")">
            #{id}
          </foreach>
          order by id
        </script>
        """)
    List<AssetDO> exportable(@Param("ids") List<Long> ids);
}
