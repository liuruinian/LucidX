package com.lucidx.common.web.validation;

/**
 * 校验分组：同一张 Cmd 在「新建 / 修改 / 查询」下的约束不同，靠分组区分，
 * 避免为了三套规则写三个几乎相同的类。
 *
 * <pre>{@code
 * public class TenantCreateCmd {
 *     @Null(groups = Update.class) @NotNull(groups = Create.class)
 *     private Long id;
 *     @NotBlank(groups = {Create.class, Update.class})
 *     private String tenantCode;
 * }
 *
 * @PostMapping
 * public R<Long> create(@Validated(ValidationGroups.Create.class) @RequestBody TenantCreateCmd cmd) { ... }
 * }</pre>
 */
public final class ValidationGroups {

    private ValidationGroups() {
    }

    /**
     * 新建：主键必须为空，防止前端指定 ID 越权写入
     */
    public interface Create {
    }

    /**
     * 修改：主键必填
     */
    public interface Update {
    }

    /**
     * 列表查询：只校验分页与筛选条件
     */
    public interface Query {
    }
}
