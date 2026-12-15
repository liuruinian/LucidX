package com.lucidx.system.app.service;

import com.lucidx.system.app.vo.DictTypeVO;

import java.util.List;

/**
 * 字典类型读用例。
 */
public interface DictTypeQueryService {

    List<DictTypeVO> tree(String keyword, String status);
}
