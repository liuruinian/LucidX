package com.lucidx.system.fixture.datascope;

import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.lucidx.common.permission.DataScope;
import com.lucidx.common.tenant.TenantIgnore;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.cursor.Cursor;

/**
 * 仅测试夹具，业务归属表不进入生产迁移。所有路径走真实 MyBatis-Plus 链。
 */
public interface DataScopeDocumentMapper {
	@DataScope("system:user:list")
	@Select("select id from a2_document where state='OPEN' order by id")
	List<Long> list();

	@DataScope("system:user:list")
	@Select("select id from a2_document where state='OPEN' order by id")
	IPage<Long> page(IPage<Long> page);

	@DataScope("system:user:list")
	@Select("select * from a2_document where id=#{id}")
	Map<String, Object> detail(@Param("id") long id);

	@DataScope("system:user:list")
	@Select("select count(*) from a2_document where state='OPEN'")
	long count();

	@DataScope("system:user:list")
	@Select("select id from a2_document where state='OPEN' order by id")
	Cursor<Long> export();

	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@DataScope("system:user:list")
	@Select("select id from a2_document where state='OPEN' order by id")
	List<Long> tenantIgnore();

	@DataScope("system:user:update")
	@Update("update a2_document set title=#{title} where id=#{id}")
	int update(@Param("id") long id, @Param("title") String title);

	@DataScope("system:user:update")
	@Update("update a2_document set title='批量修改' where id in (1,2,3,4,6)")
	int batchUpdate();

	@DataScope("system:user:delete")
	@Delete("delete from a2_document where id in (1,2,3,4,6)")
	int batchDelete();

	@DataScope("system:user:create")
	@Insert("insert into a2_document(id,title,state) values(#{id},#{title},'OPEN')")
	int create(@Param("id") long id, @Param("title") String title);

	@DataScope("system:user:create")
	@Insert("insert into a2_document(id,title,state,owner_user_id) values(#{id},'伪造','OPEN',#{owner})")
	int forgedOwner(@Param("id") long id, @Param("owner") long owner);

	@DataScope("system:user:update")
	@Update("update a2_document set owner_user_id=99 where id=1")
	int transfer();

	@DataScope("system:user:list")
	@Select("select id from a2_document where id in (select id from a2_document)")
	List<Long> unsupported();

	@Select("select id from a2_document")
	List<Long> undeclared();
}
