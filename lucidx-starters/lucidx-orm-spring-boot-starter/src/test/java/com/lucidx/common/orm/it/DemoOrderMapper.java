package com.lucidx.common.orm.it;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.common.tenant.TenantIgnore;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface DemoOrderMapper extends BaseMapper<DemoOrderDO> {

	/**
	 * 平台视图下读取某条记录真实的租户归属；漏标 @TenantIgnore 时该查询会被追加租户条件而返回空。
	 */
	@Select("select tenant_id from t_demo_order where id = #{id}")
	Long selectTenantIdById(@Param("id") long id);

	/**
	 * 显式跨租户计数：标了 {@link TenantIgnore}，租户拦截器应当放行。
	 */
	@TenantIgnore(TenantIgnore.Reason.CROSS_TENANT_QUERY)
	@Select("select count(*) from t_demo_order")
	long countAllCrossTenant();

	@Insert("insert into t_demo_order(id, tenant_id, name) values(#{id}, 9001, #{name})")
	int insertExplicitCurrentTenant(@Param("id") long id, @Param("name") String name);

	@Insert("insert into t_demo_order(id, tenant_id, name) values(#{id}, 9002, #{name})")
	int insertExplicitForeignTenant(@Param("id") long id, @Param("name") String name);

	@Insert("insert into t_demo_order(id, tenant_id, name) values(#{id}, #{tenantId}, #{name})")
	int insertParameterizedTenant(@Param("id") long id, @Param("tenantId") long tenantId,
			@Param("name") String name);
}
