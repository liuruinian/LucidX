package com.lucidx.system.infrastructure.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lucidx.system.infrastructure.dataobject.ResourceDO;
import com.lucidx.system.infrastructure.dataobject.ResourceRow;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 资源树 Mapper。
 *
 * <p>全局表（在忽略清单里），不受租户拦截器影响；但任何把资源授给租户的动作
 * 都必须自己校验 {@code scope} 与权限池。</p>
 */
public interface ResourceMapper extends BaseMapper<ResourceDO> {

    /** 展开用最小投影（只取父子与类型） */
    @Select("select id, parent_id, resource_type, status from lx_sys_resource where del_flag = '0'")
    List<ResourceRow> selectResourceRows();
}
