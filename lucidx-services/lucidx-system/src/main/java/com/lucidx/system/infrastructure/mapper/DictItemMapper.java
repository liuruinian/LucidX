package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.domain.gateway.DictItemGateway.Key;
import com.lucidx.system.infrastructure.dataobject.DictItemDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jspecify.annotations.Nullable;

/**
 * 字典项 Mapper。全局表，无租户列。
 */
public interface DictItemMapper extends BaseMapper<DictItemDO> {

	@Select("""
		<script>
		SELECT id, type_code, label, value, sort_no, status, remark
		FROM lx_sys_dict_item WHERE (type_code, value) IN
		<foreach collection="keys" item="k" open="(" separator="," close=")">
			(#{k.typeCode}, #{k.value})
		</foreach>
		ORDER BY id FOR UPDATE
		</script>
		""")
	List<DictItemDO> lockByKeys(@Param("keys") List<Key> keys);

	@Insert("""
		<script>
		INSERT INTO lx_sys_dict_item (id, type_code, label, value, sort_no, status, remark, created_by, updated_by)
		VALUES
		<foreach collection="rows" item="r" separator=",">
			(#{r.id}, #{r.typeCode}, #{r.label}, #{r.value}, #{r.sortNo}, #{r.status}, #{r.remark}, #{actor}, #{actor})
		</foreach>
		</script>
		""")
	int insertRows(@Param("rows") List<DictItemDO> rows, @Param("actor") @Nullable String actor);

	@Update("""
		<script>
		UPDATE lx_sys_dict_item d
		SET label = incoming.label, sort_no = incoming.sort_no, status = incoming.status,
			remark = incoming.remark, updated_by = #{actor}, updated_at = current_timestamp
		FROM (VALUES
		<foreach collection="rows" item="r" separator=",">
			(CAST(#{r.id} AS bigint), #{r.label}, CAST(#{r.sortNo} AS integer), #{r.status}, #{r.remark})
		</foreach>
		) AS incoming(id, label, sort_no, status, remark)
		WHERE d.id = incoming.id
		</script>
		""")
	int updateRows(@Param("rows") List<DictItemDO> rows, @Param("actor") @Nullable String actor);
}
