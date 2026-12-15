package com.lucidx.system.app.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * 新建租户入参。
 *
 * <p>不带 {@code id}：主键由服务端雪花生成，前端指定主键等于允许越权写入。
 * 这也是不继承 {@code BaseCmd} 的原因——基类里的 id 在这里只会变成"要不要校验为空"的噪音。</p>
 */
@Data
public class TenantCreateCmd {

    /** 租户编码会进 JWT、日志与 Redis key，规则与领域层保持一致 */
    @NotBlank(message = "租户编码不能为空")
    @Pattern(regexp = "^[a-z][a-z0-9_-]{1,63}$",
            message = "租户编码必须是小写字母开头、仅含小写字母/数字/下划线/中划线，长度 2~64")
    private String tenantCode;

    @NotBlank(message = "租户名称不能为空")
    @Size(max = 128, message = "租户名称不超过 128 字符")
    private String tenantName;

    /** PLATFORM / ENTERPRISE，缺省 ENTERPRISE */
    @Pattern(regexp = "(?i)PLATFORM|ENTERPRISE", message = "租户类型只能是 PLATFORM 或 ENTERPRISE")
    private String tenantType;

    /** ROW / SCHEMA / DATASOURCE，缺省 ROW */
    @Pattern(regexp = "(?i)ROW|SCHEMA|DATASOURCE", message = "隔离模式只能是 ROW / SCHEMA / DATASOURCE")
    private String isolationMode;

    private String schemaName;

    private String dsKey;

    /** 到期时间；为空表示长期有效 */
    private OffsetDateTime expireAt;

    /** 人数上限；为空表示不限制 */
    @Min(value = 1, message = "人数上限必须大于 0")
    private Integer maxUsers;
}
