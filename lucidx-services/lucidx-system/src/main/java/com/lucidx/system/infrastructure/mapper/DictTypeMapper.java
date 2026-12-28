package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.infrastructure.dataobject.DictTypeDO;

/**
 * 字典类型 Mapper。
 *
 * <p>{@code lx_sys_dict_type} 是全局表，无租户列；租户忽略清单必须与数据库迁移保持一致。</p>
 */
public interface DictTypeMapper extends BaseMapper<DictTypeDO> {
}
