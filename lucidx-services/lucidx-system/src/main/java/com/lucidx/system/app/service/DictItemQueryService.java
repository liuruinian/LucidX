package com.lucidx.system.app.service;

import java.util.List;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.DictPageQuery;
import com.lucidx.system.app.vo.DictItemVO;
import org.jspecify.annotations.Nullable;

/**
 * 字典项读用例。
 */
public interface DictItemQueryService {

	PageResult<DictItemVO> page(DictPageQuery query);

	DictItemVO detail(long id);

	List<DictItemVO> items(String typeCode);

	List<DictItemVO> listForExport(String typeCode, String keyword, String status);

	List<DictItemVO> listForExport(DictPageQuery query, @Nullable List<Long> ids);
}
