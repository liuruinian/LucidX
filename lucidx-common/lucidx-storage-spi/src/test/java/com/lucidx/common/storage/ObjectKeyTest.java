package com.lucidx.common.storage;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ObjectKeyTest {
    @Test
    void createsUnpredictableKeysPartitionedByTenant() {
        var first = ObjectKey.generate(12L);
        var next = ObjectKey.generate(12L);

        assertThat(first.value()).matches("12/[a-f0-9]{32}");
        assertThat(first).isNotEqualTo(next);
        assertThat(new ObjectKey(first.value())).isEqualTo(first);
        assertThat(first.tenantId()).isEqualTo(12L);
        assertThatIllegalArgumentException().isThrownBy(() -> ObjectKey.generate(0L));
    }

    @Test
    void rejectsAnyPathOrNonCanonicalTenantComponent() {
        String part = "b".repeat(32);
        for (String invalid : new String[]{null, "/root", "../" + part, "1\\" + part, "01/" + part, "1/" + part + "/..",
            "1//" + part, "1/" + part + ".txt", "1/%2F", "0/" + part, "9999999999999999999/" + part}) {
            assertThatIllegalArgumentException().isThrownBy(() -> new ObjectKey(invalid));
        }
    }
}
