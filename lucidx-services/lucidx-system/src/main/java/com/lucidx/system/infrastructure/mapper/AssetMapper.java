// lucidx-codegen:v1 system:asset
package com.lucidx.system.infrastructure.mapper;

import java.util.Set;

import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import com.lucidx.common.permission.DataScope;
import com.lucidx.system.infrastructure.dataobject.AssetDO;

public interface AssetMapper {
    @DataScope("system:asset:list")
    @Select("""
        <script>
          select * from lx_demo_asset
          <if test="code != null and code != ''">
            where code = #{code}
          </if>
          order by id desc
        </script>
        """)
    IPage<AssetDO> page(IPage<AssetDO> page, @Param("code") String code);

    @DataScope("system:asset:list")
    @Select("select * from lx_demo_asset where id = #{id}")
    AssetDO find(@Param("id") long id);

    @DataScope("system:asset:create")
    @Insert("""
        insert into lx_demo_asset (
          id,
          code,
          name,
          quantity,
          enabled,
          email,
          created_by, updated_by
        ) values (
          #{row.id},
          #{row.code},
          #{row.name},
          #{row.quantity},
          #{row.enabled},
          #{row.email},
          #{actor}, #{actor}
        )
        """)
    int insert(@Param("row") AssetDO row, @Param("actor") String actor);

    @DataScope("system:asset:update")
    @Update("""
        <script>
          update lx_demo_asset set
            code = #{row.code},
            name = #{row.name},
            quantity = #{row.quantity},
            enabled = #{row.enabled},
            <if test="submitted.contains('system:asset:field:email')">
              email = #{row.email},
            </if>
            updated_by = #{actor},
            updated_at = current_timestamp
          where id = #{row.id}
        </script>
        """)
    int update(@Param("row") AssetDO row, @Param("submitted") Set<String> submitted, @Param("actor") String actor);

    @DataScope("system:asset:delete")
    @Delete("delete from lx_demo_asset where id = #{id}")
    int delete(@Param("id") long id);
}
