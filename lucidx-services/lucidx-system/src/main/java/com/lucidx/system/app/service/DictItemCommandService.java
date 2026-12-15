package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.DictItemCreateCmd;
import com.lucidx.system.app.dto.DictItemUpdateCmd;

import java.util.List;

/**
 * 字典项写用例。
 */
public interface DictItemCommandService {

    long create(DictItemCreateCmd cmd);

    void update(DictItemUpdateCmd cmd);

    void delete(long id);

    void changeStatus(List<Long> ids, String status);

    void batchDelete(List<Long> ids);
}
