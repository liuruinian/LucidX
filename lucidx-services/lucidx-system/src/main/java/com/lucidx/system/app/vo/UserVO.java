package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 用户列表/详情响应。
 *
 * <p>没有 {@code passwordHash} 字段——不是靠"记得不填"，而是结构上无处可填。</p>
 */
@Data
public class UserVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long id;

    private String username;

    private String nickname;

    private String email;

    private String mobile;

    /** ACTIVE / DISABLED */
    private String status;

    /** 角色主键列表；详情接口才返回 */
    private List<Long> roleIds;
}
