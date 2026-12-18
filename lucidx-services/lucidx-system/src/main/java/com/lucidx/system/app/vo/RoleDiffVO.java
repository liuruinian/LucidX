package com.lucidx.system.app.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 授权差集预览：勾选后「会新增哪些资源 / 会移除哪些资源」。
 *
 * <p>为什么需要它：写时展开会把父节点下的子孙一并落库，管理员只勾了一个菜单却多出十几个权限，
 * 不给预览就变成了"点一下、变一堆"。差集直接比对 ID 集合，不做展示名拼接——前端拿 ID 去树上高亮即可。</p>
 */
@Data
public class RoleDiffVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 本次会新增的资源（展开后 - 已授权）
     */
    private List<Long> added;

    /**
     * 本次会移除的资源（已授权 - 展开后）
     */
    private List<Long> removed;

    /**
     * 展开后的授权总数，管理员可以据此判断是否触发了写时展开
     */
    private int total;
}
