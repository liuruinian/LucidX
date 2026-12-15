package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;

/**
 * 路由同步逐条错误。
 */
@Data
public class RouteSyncErrorVO implements Serializable {

    private static final long serialVersionUID = 1L;

    private String routeKey;

    private String message;
}
