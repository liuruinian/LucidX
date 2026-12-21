package com.lucidx.system.domain.model.value;

import java.util.Objects;

/** 同一绑定同时仅有一个有效投递者。重新领取后必须使用数据库保存的操作。 */
public record ApiKeySyncLease(long id, String owner, Action action) {

	public ApiKeySyncLease {
		if (id <= 0 || owner == null || owner.isBlank()) {
			throw new IllegalArgumentException("无效的 API-Key 同步租约");
		}
		Objects.requireNonNull(action);
	}

	@Override
	public String toString() {
		return "ApiKeySyncLease[id=" + this.id + ", action=" + this.action + "]";
	}

	public enum Action {
		LABELS,
		CREDENTIAL,
		DELETE
	}

}
