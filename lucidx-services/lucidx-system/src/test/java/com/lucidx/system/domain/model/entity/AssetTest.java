// lucidx-codegen:v1 system:asset
package com.lucidx.system.domain.model.entity;

import org.junit.jupiter.api.Test;

import com.lucidx.common.core.ServiceException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AssetTest {
    @Test
    void acceptsNormalizedKeysAndRejectsIncompleteOrAmbiguousIdentity() {
        var valid = value(1L, "A");

        assertThat(valid.id()).isEqualTo(1L);
        assertThat(valid.code()).isEqualTo("A");
        assertThat(valid.toString()).doesNotContain("code=");
        assertThatThrownBy(() -> value(0, "A")).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> value(1, null)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> value(1, " ")).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> value(1, " A")).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> value(1, "a".repeat(65))).isInstanceOf(ServiceException.class);
    }

    private Asset value(long id, String code) {
        return new Asset(
            id,
            code,
            "A",
            1,
            true,
            null
        );
    }
}
