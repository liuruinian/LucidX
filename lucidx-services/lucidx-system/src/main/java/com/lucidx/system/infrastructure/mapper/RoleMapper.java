package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.infrastructure.dataobject.RoleDO;

/**
 * 角色表 Mapper。
 *
 * <p>资源树投影查询已移到 {@link ResourceMapper}（资源域自己负责自己的表）。</p>
 */
public interface RoleMapper extends BaseMapper<RoleDO> {
}
