package com.lucidx.system.app.service;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.DictPageQuery;
import com.lucidx.system.app.vo.DictItemVO;

import java.util.List;

/**
 * 字典项读用例。
 */
public interface DictItemQueryService {

    PageResult<DictItemVO> page(DictPageQuery query);

    DictItemVO detail(long id);

    List<DictItemVO> items(String typeCode);

    List<DictItemVO> listForExport(String typeCode, String keyword, String status);
}
