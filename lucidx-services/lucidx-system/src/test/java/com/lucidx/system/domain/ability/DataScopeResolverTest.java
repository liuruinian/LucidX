package com.lucidx.system.domain.ability;

import com.lucidx.common.core.ServiceException;
import com.lucidx.system.domain.model.entity.Department;
import com.lucidx.system.domain.model.entity.Role;
import com.lucidx.system.domain.model.entity.RoleDataScope;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataScopeResolverTest {
    private final List<Department> tree = List.of(dept(11, 10, 0, "ACTIVE"), dept(12, 10, 11, "ACTIVE"), dept(13, 20, 0, "ACTIVE"));

    @Test
    void primaryAndTreeNeverImplyPartTimeMembership() {
        assertThat(resolve(List.of(role(1, "DEPT")), 11L, tree, Map.of()).departmentIds()).containsExactly(11L);
        assertThat(resolve(List.of(role(1, "DEPT_TREE")), 11L, tree, Map.of()).departmentIds()).containsExactlyInAnyOrder(11L, 12L);
        assertThat(resolve(List.of(role(1, "DEPT_TREE")), null, tree, Map.of()).denied()).isTrue();
    }

    @Test
    void disabledAncestorAndOrganizationRemoveDepartment() {
        var disabled = List.of(dept(11, 10, 0, "DISABLED"), dept(12, 10, 11, "ACTIVE"));
        assertThat(resolve(List.of(role(1, "DEPT_TREE")), 12L, disabled, Map.of()).denied()).isTrue();
        var result = DataScopeResolver.resolve(1L, 2L, 0L, "order:read", List.of(role(1, "DEPT")), 11L, tree, Set.of(20L), Map.of());
        assertThat(result.denied()).isTrue();
        assertThat(result.primaryDepartmentId()).isNull();
    }

    @Test
    void scopedRolesUnionSelfAndExplicitCustomOnly() {
        var result = resolve(List.of(role(1, "SELF"), role(2, "CUSTOM")), 11L, tree,
            Map.of(2L, new RoleDataScope(List.of(20L, 99L), List.of(12L, 98L))));
        assertThat(result.self()).isTrue();
        assertThat(result.all()).isFalse();
        assertThat(result.organizationIds()).containsExactly(20L);
        assertThat(result.departmentIds()).containsExactly(12L);
        assertThat(result.primaryOrganizationId()).isEqualTo(10L);
    }

    @Test
    void missingCustomAndUnknownStoredScopeFailClosed() {
        assertThatThrownBy(() -> resolve(List.of(role(1, "CUSTOM")), 11L, tree, Map.of())).isInstanceOf(ServiceException.class);
        var corrupt = Role.restore(1L, "ROLE_BAD", "非法存量", "SQL", false, "ACTIVE");
        assertThatThrownBy(() -> resolve(List.of(corrupt), 11L, tree, Map.of())).isInstanceOf(ServiceException.class);
        assertThat(resolve(List.of(role(1, "CUSTOM")), 11L, tree, Map.of(1L, RoleDataScope.empty())).denied()).isTrue();
    }

    @Test
    void disabledRolesDoNotContributeAll() {
        var inactive = role(1, "ALL").changeStatus("DISABLED");
        assertThat(resolve(List.of(inactive), 11L, tree, Map.of()).denied()).isTrue();
        assertThat(resolve(List.of(role(1, "ALL")), 11L, tree, Map.of()).all()).isTrue();
    }

    @Test
    void customSelectionsNormalizeAndValidate() {
        assertThat(new RoleDataScope(List.of(2L, 1L, 2L), null).organizationIds()).containsExactly(1L, 2L);
        assertThatThrownBy(() -> new RoleDataScope(List.of(-1L), null)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new RoleDataScope(null, java.util.Collections.nCopies(101, 1L))).isInstanceOf(ServiceException.class);
    }

    private com.lucidx.common.permission.DataScopePolicy resolve(List<Role> roles, Long primary, List<Department> nodes, Map<Long, RoleDataScope> custom) {
        return DataScopeResolver.resolve(1L, 2L, 0L, "order:read", roles, primary, nodes, Set.of(10L, 20L), custom);
    }

    private Role role(long id, String scope) {
        return Role.create(id, "ROLE_SCOPE", "权限角色", scope);
    }

    private Department dept(long id, long org, long parent, String status) {
        return new Department(id, org, parent, "DEPT" + id, "部门" + id, 0, status);
    }
}
