package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.infrastructure.dataobject.DictTypeDO;

/**
 * 字典类型 Mapper。全局表，无租户列。
 */
public interface DictTypeMapper extends BaseMapper<DictTypeDO> {
}
