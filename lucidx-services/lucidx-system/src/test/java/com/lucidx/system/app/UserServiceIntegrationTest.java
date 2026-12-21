package com.lucidx.system.app;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.constant.LxConstants;
import com.lucidx.common.tenant.IsolationMode;
import com.lucidx.common.tenant.LxTenant;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.dto.UserPageQuery;
import com.lucidx.system.app.dto.UserPasswordCmd;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.app.service.UserQueryService;
import com.lucidx.system.app.vo.UserVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 用户域端到端验收：真实 PG + 真实租户拦截器 + 真实 BCrypt。
 */
@DisplayName("用户域端到端")
class UserServiceIntegrationTest extends AbstractPersistenceIntegrationTest {

    private static final LxTenant TENANT_A = LxTenant.of(9001L, "tenant-a", IsolationMode.ROW, 0L);
    private static final LxTenant TENANT_B = LxTenant.of(9002L, "tenant-b", IsolationMode.ROW, 0L);

    @Autowired
    private UserCommandService userCommandService;

    @Autowired
    private UserQueryService userQueryService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private static <T> T as(LxTenant tenant, Supplier<T> action) {
        return TenantContextHolder.callWith(tenant, action);
    }

    private static UserCreateCmd userCmd(String username, String password) {
        UserCreateCmd cmd = new UserCreateCmd();
        cmd.setUsername(username);
        cmd.setPassword(password);
        cmd.setNickname(username + "-nick");
        return cmd;
    }

    @BeforeEach
    void cleanUp() {
        jdbcTemplate.execute("truncate table lx_sys_user_role");
        jdbcTemplate.execute("truncate table lx_sys_user_department, lx_sys_user_post, lx_sys_user");
        // bindRoles 会递增租户会话版本，需要租户行存在
        ensureTenant(9001L, "tenant-a");
        ensureTenant(9002L, "tenant-b");
    }

    @Test
    @DisplayName("建用户：密码只落哈希，认证快照能取到且 BCrypt 校验通过")
    void createShouldStoreBcryptHashOnly() {
        long userId = as(TENANT_A, () -> userCommandService.create(userCmd("alice", "Passw0rd!")));

        String storedHash = jdbcTemplate.queryForObject(
            "select password_hash from lx_sys_user where id = ?", String.class, userId);
        assertThat(storedHash).startsWith("$2").doesNotContain("Passw0rd!");
        assertThat(passwordEncoder.matches("Passw0rd!", storedHash)).isTrue();

        var auth = userQueryService.snapshotForAuthentication("tenant-a", "alice");
        assertThat(auth.userId()).isEqualTo(userId);
        assertThat(auth.tenantId()).isEqualTo(9001L);
        assertThat(auth.tenantCode()).isEqualTo("tenant-a");
        assertThat(auth.active()).isTrue();
        assertThat(auth.toString()).doesNotContain("$2");
    }

    @Test
    @DisplayName("同租户用户名唯一、跨租户可同名")
    void usernameShouldBeUniquePerTenant() {
        as(TENANT_A, () -> userCommandService.create(userCmd("alice", "Passw0rd!")));

        assertThatThrownBy(() -> as(TENANT_A, () -> userCommandService.create(userCmd("alice", "Passw0rd!"))))
            .isInstanceOf(ServiceException.class)
            .extracting(e -> ((ServiceException) e).getCode())
            .isEqualTo(ErrorCode.CONFLICT.getCode());

        long otherTenantUserId = as(TENANT_B, () -> userCommandService.create(userCmd("alice", "Passw0rd!")));
        assertThat(userQueryService.snapshotById(otherTenantUserId).tenantCode()).isEqualTo("tenant-b");
    }

    @Test
    @DisplayName("修改基本资料保留未提交的敏感字段，状态可停用")
    void updateShouldOverwriteProfile() {
        long userId = as(TENANT_A, () -> userCommandService.create(userCmd("alice", "Passw0rd!")));

        var cmd = new com.lucidx.system.app.dto.UserUpdateCmd();
        cmd.setId(userId);
        jdbcTemplate.update("update lx_sys_user set email='alice@example.com', mobile='13800000000' where id=?", userId);
        cmd.setNickname("爱丽丝");
        cmd.setStatus("DISABLED");
        as(TENANT_A, () -> {
            userCommandService.update(cmd);
            return null;
        });

        UserVO detail = as(TENANT_A, () -> userQueryService.detail(userId));
        assertThat(detail.getNickname()).isEqualTo("爱丽丝");
        assertThat(detail.getEmail()).isNull();
        assertThat(jdbcTemplate.queryForObject("select email from lx_sys_user where id=?", String.class, userId)).isEqualTo("alice@example.com");
        assertThat(jdbcTemplate.queryForObject("select mobile from lx_sys_user where id=?", String.class, userId)).isEqualTo("13800000000");
        assertThat(detail.getStatus()).isEqualTo(LxConstants.STATUS_DISABLED);
    }

    @Test
    @DisplayName("重置密码：旧密码失效、新密码生效")
    void resetPasswordShouldReplaceHash() {
        long userId = as(TENANT_A, () -> userCommandService.create(userCmd("alice", "Passw0rd!")));

        UserPasswordCmd cmd = new UserPasswordCmd();
        cmd.setPassword("N3wPassw0rd!");
        as(TENANT_A, () -> {
            userCommandService.resetPassword(userId, cmd);
            return null;
        });

        String hash = jdbcTemplate.queryForObject(
            "select password_hash from lx_sys_user where id = ?", String.class, userId);
        assertThat(passwordEncoder.matches("N3wPassw0rd!", hash)).isTrue();
        assertThat(passwordEncoder.matches("Passw0rd!", hash)).isFalse();
    }

    @Test
    @DisplayName("绑定角色：关系落库、去重生效、租户会话版本 +1")
    void bindRolesShouldPersistAndBumpTenantVersion() {
        jdbcTemplate.update("""
            insert into lx_sys_role(id, tenant_id, role_code, role_name)
            values (10, 9001, 'TEST_ONE', '用户角色一'), (20, 9001, 'TEST_TWO', '用户角色二')
            """);
        try {
            long userId = as(TENANT_A, () -> userCommandService.create(userCmd("alice", "Passw0rd!")));
            long versionBefore = tenantVersion(9001L);

            UserRoleCmd cmd = new UserRoleCmd();
            cmd.setRoleIds(List.of(10L, 20L, 10L));
            as(TENANT_A, () -> {
                userCommandService.bindRoles(userId, cmd);
                return null;
            });

            assertThat(jdbcTemplate.queryForList(
                "select role_id from lx_sys_user_role where user_id = ? order by role_id",
                Long.class, userId)).containsExactly(10L, 20L);
            assertThat(tenantVersion(9001L)).isEqualTo(versionBefore + 1);
            assertThat(as(TENANT_A, () -> userQueryService.detail(userId)).getRoleIds())
                .containsExactly(10L, 20L);
        } finally {
            jdbcTemplate.update("delete from lx_sys_role where tenant_id = ? and role_code in ('TEST_ONE', 'TEST_TWO')", 9001L);
        }
    }

    @Test
    void bindingForeignOrMissingRolesPreservesExistingGrantsAndSessionVersion() {
        long user = as(TENANT_A, () -> userCommandService.create(userCmd("operator", java.util.UUID.randomUUID().toString())));
        long before = tenantVersion(TENANT_A.tenantId());
        jdbcTemplate.update("""
            insert into lx_sys_role(id, tenant_id, role_code, role_name)
            values (990011, 9001, 'FIXTURE_A', '本租户'), (990012, 9002, 'FIXTURE_B', '其他租户')
            """);
        jdbcTemplate.update("insert into lx_sys_user_role(user_id, role_id) values (?, 990011)", user);

        try {
            for (long invalid : new long[]{990012L, 990013L}) {
                var assignment = new UserRoleCmd();
                assignment.setRoleIds(List.of(990011L, invalid));

                assertThatThrownBy(() -> TenantContextHolder.runWith(TENANT_A, () -> userCommandService.bindRoles(user, assignment)))
                    .isInstanceOfSatisfying(ServiceException.class, error ->
                        assertThat(error.getCode()).isEqualTo(ErrorCode.NOT_FOUND.getCode()));

                assertThat(tenantVersion(TENANT_A.tenantId())).isEqualTo(before);
                assertThat(jdbcTemplate.queryForList(
                    "select role_id from lx_sys_user_role where user_id = ?", Long.class, user
                )).containsExactly(990011L);
            }
        } finally {
            jdbcTemplate.update("delete from lx_sys_user_role where user_id = ?", user);
            jdbcTemplate.update("delete from lx_sys_role where id in (990011, 990012)");
        }
    }

    @Test
    @DisplayName("跨租户访问：tenant-b 查不到 tenant-a 的用户，也不能改它的角色绑定")
    void otherTenantShouldNotTouchUser() {
        long userA = as(TENANT_A, () -> userCommandService.create(userCmd("alice", "Passw0rd!")));

        assertThatThrownBy(() -> as(TENANT_B, () -> userQueryService.detail(userA)))
            .isInstanceOf(ServiceException.class)
            .extracting(e -> ((ServiceException) e).getCode())
            .isEqualTo(ErrorCode.NOT_FOUND.getCode());

        UserRoleCmd cmd = new UserRoleCmd();
        cmd.setRoleIds(List.of(99L));
        assertThatThrownBy(() -> as(TENANT_B, () -> {
            userCommandService.bindRoles(userA, cmd);
            return null;
        })).isInstanceOf(ServiceException.class);
        assertThat(jdbcTemplate.queryForList(
            "select role_id from lx_sys_user_role where user_id = ?", Long.class, userA)).isEmpty();
    }

    @Test
    @DisplayName("分页只看本租户；删除后用户名可复用")
    void pageShouldStayInTenantAndDeleteShouldFreeUsername() {
        long userA = as(TENANT_A, () -> userCommandService.create(userCmd("alice", "Passw0rd!")));
        as(TENANT_B, () -> userCommandService.create(userCmd("alice", "Passw0rd!")));
        as(TENANT_A, () -> userCommandService.create(userCmd("bob", "Passw0rd!")));

        assertThat(as(TENANT_A, () -> userQueryService.page(new UserPageQuery()).total())).isEqualTo(2L);
        assertThat(as(TENANT_B, () -> userQueryService.page(new UserPageQuery()).total())).isEqualTo(1L);

        as(TENANT_A, () -> {
            userCommandService.delete(userA);
            return null;
        });
        assertThatThrownBy(() -> as(TENANT_A, () -> userQueryService.detail(userA)))
            .isInstanceOf(ServiceException.class);

        long recreated = as(TENANT_A, () -> userCommandService.create(userCmd("alice", "Passw0rd!")));
        assertThat(recreated).isNotEqualTo(userA);
    }

    private long tenantVersion(long tenantId) {
        return jdbcTemplate.queryForObject(
            "select session_version from lx_sys_tenant where id = ?", Long.class, tenantId);
    }

    private void ensureTenant(long id, String code) {
        jdbcTemplate.update("insert into lx_sys_tenant (id, tenant_code, tenant_name) values (?, ?, ?) "
            + "on conflict (id) do nothing", id, code, code);
    }
}
