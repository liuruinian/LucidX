package com.lucidx.common.dto;

import lombok.Data;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 通用 VO 基类：列表/详情响应的公共审计字段。
 *
 * <p>时间统一用 {@link OffsetDateTime}：库里的 {@code timestamptz} 带时区，
 * 退回 {@code LocalDateTime} 会丢掉偏移量，跨时区租户看到的时间是错的。</p>
 */
@Data
public class BaseVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String createdBy;

    private OffsetDateTime createdAt;

    private String updatedBy;

    private OffsetDateTime updatedAt;
}
