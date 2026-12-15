package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.infrastructure.dataobject.DictItemDO;

/**
 * 字典项 Mapper。全局表，无租户列。
 */
public interface DictItemMapper extends BaseMapper<DictItemDO> {
}
