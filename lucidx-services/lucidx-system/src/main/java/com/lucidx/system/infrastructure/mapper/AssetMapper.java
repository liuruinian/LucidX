// lucidx-codegen:v1 system:asset
package com.lucidx.system.infrastructure.mapper;

import java.util.Set;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.lucidx.common.permission.DataScope;
import com.lucidx.system.infrastructure.dataobject.AssetDO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 资产数据访问 Mapper。
 *
 * <p>所有业务操作必须保留数据范围注解；排序字段由模板白名单生成。</p>
 */
public interface AssetMapper {
	@DataScope("system:asset:list")
	@Select("""
		<script>
		\s\sselect * from lx_demo_asset
		\s\s<if test="code != null and code != ''">
		\s\s\s\swhere code = #{code}
		\s\s</if>
		\s\s<choose>
		\s\s\t<when test="orderBy == 'code'">
		\s\s\t\torder by lower(code) <if test="descending">desc</if><if test="!descending">asc</if>, id asc
		\s\s\t</when>
		\s\s\t<when test="orderBy == 'name'">
		\s\s\t\torder by lower(name) <if test="descending">desc</if><if test="!descending">asc</if>, id asc
		\s\s\t</when>
		\s\s\t<when test="orderBy == 'quantity'">
		\s\s\t\torder by quantity <if test="descending">desc</if><if test="!descending">asc</if>, id asc
		\s\s\t</when>
		\s\s\t<when test="orderBy == 'enabled'">
		\s\s\t\torder by enabled <if test="descending">desc</if><if test="!descending">asc</if>, id asc
		\s\s\t</when>
		\s\s\t<when test="orderBy == 'email'">
		\s\s\t\torder by lower(email) <if test="descending">desc</if><if test="!descending">asc</if>, id asc
		\s\s\t</when>
		\s\s\t<otherwise>order by id desc</otherwise>
		\s\s</choose>
		</script>
		""")
	IPage<AssetDO> page(IPage<AssetDO> page, @Param("code") String code,
			@Param("orderBy") String orderBy, @Param("descending") boolean descending);

	@DataScope("system:asset:list")
	@Select("select * from lx_demo_asset where id = #{id}")
	AssetDO find(@Param("id") long id);

	@DataScope("system:asset:create")
	@Insert("""
		insert into lx_demo_asset (
		\s\sid,
		\s\scode,
		\s\sname,
		\s\squantity,
		\s\senabled,
		\s\semail,
		\s\screated_by, updated_by
		) values (
		\s\s#{row.id},
		\s\s#{row.code},
		\s\s#{row.name},
		\s\s#{row.quantity},
		\s\s#{row.enabled},
		\s\s#{row.email},
		\s\s#{actor}, #{actor}
		)
		""")
	int insert(@Param("row") AssetDO row, @Param("actor") String actor);

	@DataScope("system:asset:update")
	@Update("""
		<script>
		\s\supdate lx_demo_asset set
		\s\s\s\scode = #{row.code},
		\s\s\s\sname = #{row.name},
		\s\s\s\squantity = #{row.quantity},
		\s\s\s\senabled = #{row.enabled},
		\s\s\s\s<if test="submitted.contains('system:asset:field:email')">
		\s\s\s\s\s\semail = #{row.email},
		\s\s\s\s</if>
		\s\s\s\supdated_by = #{actor},
		\s\s\s\supdated_at = current_timestamp
		\s\swhere id = #{row.id}
		</script>
		""")
	int update(@Param("row") AssetDO row, @Param("submitted") Set<String> submitted, @Param("actor") String actor);

	@DataScope("system:asset:delete")
	@Delete("delete from lx_demo_asset where id = #{id}")
	int delete(@Param("id") long id);
}
