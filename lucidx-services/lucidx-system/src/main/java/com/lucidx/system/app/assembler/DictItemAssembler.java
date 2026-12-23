package com.lucidx.system.app.assembler;

import com.lucidx.system.app.service.support.DictRevision;
import com.lucidx.system.app.vo.DictItemVO;
import com.lucidx.system.domain.model.entity.DictItem;

/**
 * 字典项领域对象 → 视图对象。
 */
public final class DictItemAssembler {

	private DictItemAssembler() {
	}

	public static DictItemVO toVO(DictItem dictItem, boolean systemFlag) {
		DictItemVO vo = new DictItemVO();
		vo.setRevision(DictRevision.item(dictItem));
		vo.setId(dictItem.getId());
		vo.setTypeCode(dictItem.getTypeCode());
		vo.setLabel(dictItem.getLabel());
		vo.setValue(dictItem.getValue());
		vo.setSortNo(dictItem.getSortNo());
		vo.setStatus(dictItem.getStatus());
		vo.setRemark(dictItem.getRemark());
		vo.setSystemFlag(systemFlag);
		return vo;
	}
}
