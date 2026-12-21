package com.lucidx.common.permission;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BusinessResourcesTest {
    private static final FieldDefinition CONTACT = new FieldDefinition(
        "contact",
        "system:equipment:field:contact",
        SensitiveField.Mask.MOBILE,
        Set.of("system:equipment:list")
    );

    @Test
    void contributesOnlyRegisteredFieldsToTheMatchingOperation() {
        var slice = new Slice(110000, "system:equipment", List.of(CONTACT));
        var catalog = BusinessResources.register(List.of(), List.of(slice));

        var policy = FieldPolicyResolver.resolve(
            1L, 2L, 0L, "system:equipment:list", catalog, List.of(Set.of(CONTACT.maskedPermission()))
        );

        assertThat(policy.access(CONTACT.permissionPrefix()).read()).isEqualTo(FieldAccess.Read.MASKED);
        assertThat(FieldPolicyResolver.resolve(1L, 2L, 0L, "system:user:list", catalog, List.of()).fields()).isEmpty();
        assertThat(BusinessResources.register(List.of(CONTACT), List.of())).containsExactly(CONTACT);
    }

    @Test
    void rejectsDuplicateOrCrossDomainRegistrationsBeforeServingRequests() {
        var slice = new Slice(110000, "system:equipment", List.of(CONTACT));
        var unrelated = new Slice(210000, "system:warehouse", List.of(CONTACT));
        var overlaps = new Slice(110000, "system:warehouse", List.of());
        var samePrefix = new Slice(210000, "system:equipment", List.of());
        var unreserved = new Slice(1200, "system:equipment", List.of(CONTACT));
        var foreignOperation = new FieldDefinition("x", "system:equipment:field:x", SensitiveField.Mask.EMAIL, Set.of("system:user:list"));

        for (var additions : List.of(
            List.of(slice, slice),
            List.of(unrelated),
            List.of(slice, overlaps),
            List.of(slice, samePrefix),
            List.of(unreserved),
            List.of(new Slice(110000, "system:equipment", List.of(foreignOperation)))
        )) {
            assertThatThrownBy(() -> BusinessResources.register(List.of(), additions))
                .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> BusinessResources.register(List.of(CONTACT), List.of(slice)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    private record Slice(
        long menuId,
        String prefix,
        List<FieldDefinition> fields
    ) implements BusinessResources {
        @Override
        public int migrationVersion() {
            return Math.toIntExact(menuId / 10_000 + 7);
        }

        @Override
        public String resourceSeed() {
            return "R__equipment_" + menuId + "_resource_seed.sql";
        }
    }
}
