package com.lucidx.system.domain.model.entity;

import com.lucidx.common.core.ServiceException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrganizationModelTest {
    @Test
    void organizationShouldNormalizeAndKeepIdentity() {
        Organization value = Organization.create(1L, " HQ ", " 总公司 ", null);
        assertThat(value.organizationCode()).isEqualTo("HQ");
        assertThat(value.organizationName()).isEqualTo("总公司");
        assertThat(value.sortNo()).isZero();
        assertThat(value.active()).isTrue();
        assertThat(value.update("总公司", null, null)).isEqualTo(value);
        Organization changed = value.update("分公司", 2, "disabled");
        assertThat(changed.id()).isEqualTo(value.id());
        assertThat(changed.organizationCode()).isEqualTo(value.organizationCode());
        assertThat(changed.active()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "a#", "中文", "", "@bad"})
    void invalidCodesShouldBeRejected(String code) {
        assertThatThrownBy(() -> Organization.create(1L, code, "组织", 0)).isInstanceOf(ServiceException.class);
    }

    @Test
    void invalidIdentityNameSortAndStatusShouldBeRejected() {
        assertThatThrownBy(() -> Organization.create(0L, "HQ", "组织", 0)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> Organization.create(null, "HQ", "组织", 0)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> Organization.create(1L, "HQ", " ", 0)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> Organization.create(1L, "HQ", "名".repeat(129), 0)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> Organization.create(1L, "HQ", "组织", -1)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new Organization(1L, "HQ", "组织", 0, "UNKNOWN")).isInstanceOf(ServiceException.class);
    }

    @Test
    void departmentShouldKeepOrganizationAndCode() {
        Department value = Department.create(1L, 10L, null, "RD", "研发", null);
        assertThat(value.parentId()).isZero();
        Department changed = value.update(2L, "产品研发", null, "disabled");
        assertThat(changed.organizationId()).isEqualTo(10L);
        assertThat(changed.departmentCode()).isEqualTo("RD");
        assertThat(changed.active()).isFalse();
        assertThatThrownBy(() -> Department.create(1L, 10L, 1L, "RD", "研发", 0))
            .isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> Department.create(1L, 10L, -1L, "RD", "研发", 0))
            .isInstanceOf(ServiceException.class);
    }

    @Test
    void postShouldKeepOrganizationAndCodeWithoutRoles() {
        Post value = Post.create(1L, 10L, "ENG", "工程师", null);
        assertThat(value.active()).isTrue();
        Post changed = value.update("高级工程师", null, "disabled");
        assertThat(changed.postCode()).isEqualTo("ENG");
        assertThat(changed.organizationId()).isEqualTo(10L);
        assertThat(changed.active()).isFalse();
    }

    @Test
    void membershipShouldDeduplicateSortAndCopyLists() {
        var input = new ArrayList<>(List.of(2L, 1L, 2L));
        UserMembership value = new UserMembership(1L, input, List.of(5L, 4L, 4L));
        input.clear();
        assertThat(value.departmentIds()).containsExactly(1L, 2L);
        assertThat(value.postIds()).containsExactly(4L, 5L);
        assertThat(value).isEqualTo(new UserMembership(1L, List.of(1L, 2L), List.of(4L, 5L)));
        assertThat(UserMembership.empty()).isEqualTo(new UserMembership(null, null, null));
    }

    @Test
    void membershipShouldRequireValidPrimaryAndBoundedIds() {
        assertThatThrownBy(() -> new UserMembership(3L, List.of(1L), List.of())).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new UserMembership(null, List.of(1L), List.of())).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new UserMembership(null, List.of(), List.of(1L))).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new UserMembership(1L, List.of(), List.of())).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new UserMembership(1L, List.of(1L, -2L), List.of())).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new UserMembership(1L, java.util.Arrays.asList(1L, null), List.of())).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> new UserMembership(1L, java.util.Collections.nCopies(101, 1L), List.of())).isInstanceOf(ServiceException.class);
    }

    @Test
    void membershipSummaryShouldBeImmutable() {
        var names = new ArrayList<>(List.of("工程师"));
        UserMembershipSummary summary = new UserMembershipSummary(1L, "研发", names);
        names.clear();
        assertThat(summary.postNames()).containsExactly("工程师");
        assertThat(UserMembershipSummary.empty().postNames()).isEmpty();
    }
}
