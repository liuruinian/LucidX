package com.lucidx.common.permission;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DataScopePolicyTest {
    @Test
    void denyAndImmutableSets() {
        var ids = new HashSet<>(Set.of(7L));
        var p = new DataScopePolicy(1L, 2L, 0L, "order:read", false, false, ids, Set.of(), 7L, 8L);
        ids.add(9L);
        assertThat(p.departmentIds()).containsExactly(7L);
        assertThat(p.denied()).isFalse();
        assertThat(p.permitsCreation()).isTrue();
        assertThatThrownBy(() -> p.departmentIds().add(4L)).isInstanceOf(UnsupportedOperationException.class);
        assertThat(DataScopePolicy.deny(1L, 2L, 0L, "order:read").denied()).isTrue();
        assertThat(DataScopePolicy.deny(1L, 2L, 0L, "order:read").permitsCreation()).isFalse();
    }

    @Test
    void creationUsesTrustedPrimaryOwnership() {
        assertThat(policy(true, false, Set.of(), Set.of(), null, null).permitsCreation()).isTrue();
        assertThat(policy(false, true, Set.of(), Set.of(), null, null).permitsCreation()).isTrue();
        assertThat(policy(false, false, Set.of(), Set.of(8L), 7L, 8L).permitsCreation()).isTrue();
        assertThat(policy(false, false, Set.of(9L), Set.of(10L), 7L, 8L).permitsCreation()).isFalse();
    }

    @Test
    void invalidIdentityAndScopeFail() {
        assertThatThrownBy(() -> DataScopePolicy.deny(0L, 2L, 0L, "order:read")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DataScopePolicy.deny(1L, null, 0L, "order:read")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DataScopePolicy.deny(1L, 2L, -1L, "order:read")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DataScopePolicy.deny(1L, 2L, null, "order:read")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DataScopePolicy.deny(1L, 2L, 0L, "x OR 1=1")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DataScopePolicy.deny(1L, 2L, 0L, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy(false, false, null, Set.of(), null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy(false, false, Set.of(0L), Set.of(), null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy(false, false, Set.of(), Set.of(), 1L, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> policy(false, false, Set.of(), Set.of(), 0L, 1L)).isInstanceOf(IllegalArgumentException.class);
        Set<Long> tooMany = java.util.stream.LongStream.rangeClosed(1, 2001).boxed().collect(java.util.stream.Collectors.toSet());
        assertThatThrownBy(() -> policy(false, false, tooMany, Set.of(), null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void mappingsOnlyAcceptDistinctIdentifiers() {
        assertThat(DataScopeTable.standard("orders").userColumn()).isEqualTo("owner_user_id");
        assertThatThrownBy(() -> DataScopeTable.standard("orders;drop table users")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new DataScopeTable("orders", "id", "id", "dept", "org")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DataScopeTable.standard(null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(DataScopeType.values()).hasSize(5);
    }

    private DataScopePolicy policy(boolean all, boolean self, Set<Long> departments, Set<Long> organizations, Long dept, Long org) {
        return new DataScopePolicy(1L, 2L, 0L, "order:read", all, self, departments, organizations, dept, org);
    }
}
