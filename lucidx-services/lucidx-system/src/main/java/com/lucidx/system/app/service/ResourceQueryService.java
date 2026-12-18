package com.lucidx.system.app.service;

import com.lucidx.system.app.vo.ResourceVO;

import java.util.List;

/**
 * 资源树读用例：管理端整棵树 + 当前登录用户的导航树。
 */
public interface ResourceQueryService {

    /**
     * 管理端：完整资源树（含 DIR/MENU/BUTTON/API，不过滤权限）
     */
    List<ResourceVO> tree();

    /**
     * 导航树：按「当前用户 JWT 权限 ∩ 企业权限池 ∩ 作用域」过滤后的 DIR/MENU。
     *
     * <p>无权限用户返回空列表，而不是返回整棵树再由前端藏菜单——
     * 前端隐藏只是体验，不能当权限边界。</p>
     */
    List<ResourceVO> nav();
}
