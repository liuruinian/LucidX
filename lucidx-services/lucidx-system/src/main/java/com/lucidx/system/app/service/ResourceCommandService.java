package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.ResourceCreateCmd;
import com.lucidx.system.app.dto.ResourceUpdateCmd;

/**
 * 资源树写用例。
 */
public interface ResourceCommandService {

	long create(ResourceCreateCmd cmd);

	void update(ResourceUpdateCmd cmd);

	void delete(long resourceId, String expectedRevision);
}
