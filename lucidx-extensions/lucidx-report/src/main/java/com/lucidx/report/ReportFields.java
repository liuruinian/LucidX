package com.lucidx.report;
import java.util.List;
import java.util.Set;

import com.lucidx.common.permission.FieldDefinition;
import com.lucidx.common.permission.SensitiveField;

public final class ReportFields {
    public static final String EMAIL = "system:report:field:email";

    public static final String LIST = "system:report:list";

    public static final String EXPORT = "system:report:export";

    public static final String RECORD = "system:report:record";

    public static final List<FieldDefinition> DEFINITIONS = List.of(
        new FieldDefinition("email", EMAIL, SensitiveField.Mask.EMAIL, Set.of(LIST, RECORD, EXPORT))
    );

    private ReportFields() {
    }
}
