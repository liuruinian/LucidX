package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 角色聚合的纯内存规则。
 */
@DisplayName("角色聚合")
class RoleTest {

    @Test
    @DisplayName("新建：默认 SELF 数据范围、非受保护、ACTIVE")
    void createShouldUseDefaults() {
        Role role = Role.create(1L, "ROLE_AUDITOR", "审计员", null);

        assertThat(role.getDataScope()).isEqualTo("SELF");
        assertThat(role.isProtectedRole()).isFalse();
        assertThat(role.active()).isTrue();
    }

    @Test
    @DisplayName("编码规则：大写字母开头，禁止小写与中文")
    void roleCodeShouldFollowPattern() {
        assertThatThrownBy(() -> Role.create(1L, "role_auditor", "审计员", null))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("角色编码");
        assertThatThrownBy(() -> Role.create(1L, "审计员", "审计员", null))
                .isInstanceOf(ServiceException.class);
        assertThat(Role.create(1L, "ROLE_ADMIN", "管理员", "all").getDataScope()).isEqualTo("ALL");
    }

    @Test
    @DisplayName("数据范围：只接受 ALL / SELF / DEPT / CUSTOM")
    void dataScopeShouldBeValidated() {
        assertThatThrownBy(() -> Role.create(1L, "ROLE_A", "A", "EVERYTHING"))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("数据范围");
    }

    @Test
    @DisplayName("受保护角色不可删除")
    void protectedRoleShouldNotBeDeletable() {
        Role protectedRole = Role.restore(1L, "ROLE_ADMIN", "管理员", "ALL", true, "ACTIVE");

        assertThatThrownBy(protectedRole::checkDeletable)
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(ErrorCode.OPERATION_REJECTED.getCode());
        assertThat(Role.restore(2L, "ROLE_A", "A", "SELF", false, "ACTIVE"))
                .extracting(Role::isProtectedRole).isEqualTo(false);
    }

    @Test
    @DisplayName("改名与数据范围调整不影响编码")
    void updateProfileShouldKeepCode() {
        Role role = Role.create(1L, "ROLE_AUDITOR", "审计员", "SELF").updateProfile("审计主管", "DEPT");

        assertThat(role.getRoleName()).isEqualTo("审计主管");
        assertThat(role.getDataScope()).isEqualTo("DEPT");
        assertThat(role.getRoleCode()).isEqualTo("ROLE_AUDITOR");
    }

    @Test
    @DisplayName("状态流转只接受 ACTIVE / DISABLED")
    void changeStatusShouldValidate() {
        Role role = Role.create(1L, "ROLE_AUDITOR", "审计员", null);

        assertThat(role.changeStatus("disabled").active()).isFalse();
        assertThatThrownBy(() -> role.changeStatus("LOCKED")).isInstanceOf(ServiceException.class);
    }
}
