package com.lucidx.system.infrastructure.dataobject;

/** 仅供列表映射。窗口函数在同一快照中统计当前租户的匹配行数。 */
public final class RolePageRow extends RoleDO {

	private long rowTotal;

	public long getRowTotal() {
		return this.rowTotal;
	}

	public void setRowTotal(long rowTotal) {
		this.rowTotal = rowTotal;
	}
}
