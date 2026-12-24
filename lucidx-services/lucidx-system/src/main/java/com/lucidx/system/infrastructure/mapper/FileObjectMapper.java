package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.lucidx.common.permission.DataScope;
import com.lucidx.system.domain.model.entity.FileObject;
import com.lucidx.system.infrastructure.dataobject.FileObjectDO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface FileObjectMapper {
	@DataScope("system:file:upload")
	@Insert("""
		insert into lx_file_object (id, object_key, file_name, media_type, byte_size, sha256, created_by, updated_by)
		values (#{file.id}, #{file.objectKey.value}, #{file.fileName}, #{file.mediaType},
		\s\s#{file.byteSize}, #{file.sha256}, #{actor}, #{actor})
		""")
	int insert(@Param("file") FileObject file, @Param("actor") String actor);

	@DataScope("system:file:list")
	@Select("""
		<script>
		select * from lx_file_object
		where 1 = 1
		<if test="keyword != null and keyword != ''">
			and lower(file_name) like lower(concat('%', #{keyword}, '%'))
		</if>
		<if test="mediaType != null and mediaType != ''">
			and media_type = #{mediaType}
		</if>
		<choose>
			<when test="orderBy == 'file_name'">
				order by lower(file_name) <if test="descending">desc</if><if test="!descending">asc</if>, id asc
			</when>
			<when test="orderBy == 'media_type'">
				order by lower(media_type) <if test="descending">desc</if><if test="!descending">asc</if>, id asc
			</when>
			<when test="orderBy == 'byte_size'">
				order by byte_size <if test="descending">desc</if><if test="!descending">asc</if>, id asc
			</when>
			<when test="orderBy == 'created_at'">
				order by created_at <if test="descending">desc</if><if test="!descending">asc</if>, id asc
			</when>
			<otherwise>order by id desc</otherwise>
		</choose>
		</script>
		""")
	IPage<FileObjectDO> page(IPage<FileObjectDO> page, @Param("orderBy") String orderBy,
			@Param("descending") boolean descending, @Param("keyword") String keyword,
			@Param("mediaType") String mediaType);

	@DataScope("system:file:list")
	@Select("select * from lx_file_object where id = #{id}")
	FileObjectDO forDetail(@Param("id") long id);

	@DataScope("system:file:download")
	@Select("select * from lx_file_object where id = #{id}")
	FileObjectDO forDownload(@Param("id") long id);

	@DataScope("system:file:delete")
	@Select("select * from lx_file_object where id = #{id}")
	FileObjectDO forRemoval(@Param("id") long id);

	@DataScope("system:file:delete")
	@Delete("delete from lx_file_object where id = #{id}")
	int delete(@Param("id") long id);
}
