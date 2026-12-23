package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.DictTypeCreateCmd;
import com.lucidx.system.app.dto.DictTypeUpdateCmd;
import org.jspecify.annotations.Nullable;

/**
 * 字典类型写用例。
 */
public interface DictTypeCommandService {

	long create(DictTypeCreateCmd cmd);

	void update(DictTypeUpdateCmd cmd);

	void delete(long id);

	void delete(long id, @Nullable String expectedRevision);
}
