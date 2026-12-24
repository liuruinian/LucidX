package com.lucidx.system.domain.gateway;

import com.lucidx.common.storage.ObjectKey;

public interface FileCleanupGateway {
	/**
	 * 上传前在独立事务登记清理意图。只有文件元数据和审计一同提交，才允许撤销。
	 */
	void stage(ObjectKey key, long actor);

	boolean heartbeat(ObjectKey key, long actor);

	void confirm(ObjectKey key, long actor);

	void compensate(ObjectKey key, long actor);

	void scheduleRemoval(ObjectKey key, long actor);

	int clean(int limit);
}
