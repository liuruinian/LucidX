package com.lucidx.system.app.service;

import java.util.List;

import com.lucidx.system.app.vo.DictTypeVO;

/**
 * 字典类型读用例。
 */
public interface DictTypeQueryService {

	List<DictTypeVO> tree(String keyword, String status);
}
