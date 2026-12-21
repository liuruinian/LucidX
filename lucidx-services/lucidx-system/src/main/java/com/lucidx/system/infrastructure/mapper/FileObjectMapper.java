package com.lucidx.system.infrastructure.mapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import com.lucidx.common.permission.DataScope;
import com.lucidx.system.domain.model.entity.FileObject;
import com.lucidx.system.infrastructure.dataobject.FileObjectDO;

public interface FileObjectMapper {
    @DataScope("system:file:upload")
    @Insert("""
        insert into lx_file_object (id, object_key, file_name, media_type, byte_size, sha256, created_by, updated_by)
        values (#{file.id}, #{file.objectKey.value}, #{file.fileName}, #{file.mediaType},
          #{file.byteSize}, #{file.sha256}, #{actor}, #{actor})
        """)
    int insert(@Param("file") FileObject file, @Param("actor") String actor);

    @DataScope("system:file:list")
    @Select("select * from lx_file_object order by id desc")
    IPage<FileObjectDO> page(IPage<FileObjectDO> page);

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
