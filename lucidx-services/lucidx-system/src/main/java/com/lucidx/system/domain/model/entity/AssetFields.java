// lucidx-codegen:v1 system:asset
package com.lucidx.system.domain.model.entity;

import java.util.List;
import java.util.Set;

import com.lucidx.common.permission.FieldDefinition;
import com.lucidx.common.permission.SensitiveField;

public final class AssetFields {
    private static final Set<String> OPERATIONS = Set.of(
        "system:asset:list",
        "system:asset:create",
        "system:asset:update",
        "system:asset:import",
        "system:asset:export"
    );

    public static final List<FieldDefinition> DEFINITIONS = List.of(
        new FieldDefinition(
            "email",
            "system:asset:field:email",
            SensitiveField.Mask.EMAIL,
            OPERATIONS
        )
    );

    private AssetFields() {
    }
}
