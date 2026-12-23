package com.lucidx.system.app.service;

import java.util.List;

import com.lucidx.system.app.dto.DictBatchDeleteCmd;
import com.lucidx.system.app.dto.DictBatchStatusCmd;
import com.lucidx.system.app.dto.DictItemCreateCmd;
import com.lucidx.system.app.dto.DictItemUpdateCmd;
import org.jspecify.annotations.Nullable;

/**
 * 字典项写用例。
 */
public interface DictItemCommandService {

	long create(DictItemCreateCmd cmd);

	void update(DictItemUpdateCmd cmd);

	void delete(long id);

	void delete(long id, @Nullable String expectedRevision);

	void changeStatus(List<Long> ids, String status);

	void changeStatus(DictBatchStatusCmd cmd);

	void batchDelete(List<Long> ids);

	void batchDelete(DictBatchDeleteCmd cmd);
}
