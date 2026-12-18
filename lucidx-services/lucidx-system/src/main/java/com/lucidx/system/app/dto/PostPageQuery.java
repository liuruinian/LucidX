package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Positive;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class PostPageQuery extends OrganizationPageQuery {
    private static final long serialVersionUID = 1L;
    @Positive
    private Long organizationId;
}
