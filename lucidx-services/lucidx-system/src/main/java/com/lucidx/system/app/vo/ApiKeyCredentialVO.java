package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 凭证查询 VO；永不包含 Secret。
 */
@Data
public class ApiKeyCredentialVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String appKey;

    private String consumerUsername;

    private String credentialId;

    private String credentialKeyId;

    private Integer status;

    private Integer bindStatus;

    private Long userId;

    private String bindUsername;

    private String bindNickname;

    private String syncStatus;

    private String syncMessage;

    private OffsetDateTime lastSyncAt;
}
