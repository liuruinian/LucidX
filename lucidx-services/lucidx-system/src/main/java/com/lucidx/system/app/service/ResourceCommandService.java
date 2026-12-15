package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.ResourceCreateCmd;
import com.lucidx.system.app.dto.ResourceUpdateCmd;

/**
 * 资源树写用例。
 */
public interface ResourceCommandService {

    long create(ResourceCreateCmd cmd);

    void update(ResourceUpdateCmd cmd);

    /**
     * 删除叶子节点。
     *
     * <p>存在子节点、或被任一角色授权引用时拒绝：静默级联删除会让线上角色莫名少权限。</p>
     */
    void delete(long resourceId);
}
