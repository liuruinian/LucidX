package com.lucidx.system.app.assembler;

import com.lucidx.system.app.service.support.DictRevision;
import com.lucidx.system.app.vo.DictTypeVO;
import com.lucidx.system.domain.model.entity.DictType;

/**
 * 字典类型领域对象 → 视图对象。
 *
 * <p>不透明修订令牌由类型快照字段和字典项数量共同计算。</p>
 */
public final class DictTypeAssembler {

	private DictTypeAssembler() {
	}

	public static DictTypeVO toVO(DictType dictType, long itemCount) {
		DictTypeVO vo = new DictTypeVO();
		vo.setRevision(DictRevision.type(dictType, itemCount));
		vo.setId(dictType.getId());
		vo.setTypeCode(dictType.getTypeCode());
		vo.setTypeName(dictType.getTypeName());
		vo.setDescription(dictType.getDescription());
		vo.setSystemFlag(dictType.isSystemFlag());
		vo.setStatus(dictType.getStatus());
		vo.setItemCount(itemCount);
		return vo;
	}
}
