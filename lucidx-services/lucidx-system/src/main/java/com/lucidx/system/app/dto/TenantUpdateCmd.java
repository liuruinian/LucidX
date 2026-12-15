package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 修改租户入参。
 *
 * <p>只开放「名称 / 有效期 / 人数上限」：编码是 JWT 与缓存 key 的前缀，改动等于换身份；
 * 类型与隔离模式涉及物理落点，属于迁移动作，不走普通编辑接口。</p>
 */
@Data
public class TenantUpdateCmd {

    @NotNull(message = "租户主键不能为空")
    private Long id;

    @Size(max = 128, message = "租户名称不超过 128 字符")
    private String tenantName;

    private OffsetDateTime expireAt;

    @Min(value = 1, message = "人数上限必须大于 0")
    private Integer maxUsers;
}
