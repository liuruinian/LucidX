package com.lucidx.system.app.service;

import java.util.List;

import com.lucidx.system.app.vo.DictTypeVO;

/**
 * 字典类型读用例，返回全局字典类型及字典项数量。
 */
public interface DictTypeQueryService {

	/**
	 * 按关键字和状态查询字典类型，按编码升序返回并附带字典项数量。
	 *
	 * @param keyword 可选关键字，匹配类型编码和名称；为空时不限制
	 * @param status 可选状态；为空时不限制
	 * @return 字典类型视图列表
	 */
	List<DictTypeVO> tree(String keyword, String status);
}
