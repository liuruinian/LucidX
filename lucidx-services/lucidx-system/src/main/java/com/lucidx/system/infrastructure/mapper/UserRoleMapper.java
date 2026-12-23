package com.lucidx.system.infrastructure.mapper;

import java.util.List;

import com.lucidx.system.domain.gateway.UserGateway.AssignedRole;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 用户-角色关系表（{@code lx_sys_user_role}）。
 *
 * <p>复合主键、无业务列，用 MyBatis-Plus 的 {@code BaseMapper} 反而要绕开"单主键"假设，
 * 因此直接手写 SQL。</p>
 *
 * <p><b>这张表没有 {@code tenant_id}</b>（已在忽略清单里），所以所有调用都必须先确认用户属于当前租户，
 * 否则就成了"知道 userId 就能改别家绑定"的后门。校验责任在 {@code UserGatewayImpl.replaceRoles}。</p>
 */
public interface UserRoleMapper {

	@Select("""
		SELECT r.id, r.role_code, r.role_name, r.status
		FROM lx_sys_user u JOIN lx_sys_user_role link ON link.user_id = u.id
		JOIN lx_sys_role r ON r.id = link.role_id AND r.tenant_id = u.tenant_id
		WHERE u.id = #{userId} ORDER BY r.id
		""")
	List<AssignedRole> assignedRoles(@Param("userId") long userId);

	@Insert("""
		<script>
		insert into lx_sys_user_role (user_id, role_id) values
		<foreach collection="ids" item="id" separator=",">(#{userId}, #{id})</foreach>
		</script>
		""")
	int insertBatch(@Param("userId") long userId, @Param("ids") List<Long> ids);

	@Select("select role_id from lx_sys_user_role where user_id = #{userId} order by role_id")
	List<Long> selectRoleIds(@Param("userId") long userId);

	@Insert("insert into lx_sys_user_role (user_id, role_id) values (#{userId}, #{roleId}) "
		+ "on conflict do nothing")
	int insertIgnore(@Param("userId") long userId, @Param("roleId") long roleId);

	@Delete("delete from lx_sys_user_role where user_id = #{userId}")
	int deleteByUserId(@Param("userId") long userId);

	@Delete("delete from lx_sys_user_role where role_id = #{roleId}")
	int deleteByRoleId(@Param("roleId") long roleId);
}
