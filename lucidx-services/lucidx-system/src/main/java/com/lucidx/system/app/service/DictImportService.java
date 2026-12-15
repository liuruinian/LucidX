package com.lucidx.system.app.service;

import com.lucidx.system.app.vo.DictImportResultVO;

/**
 * 字典 CSV 导入用例。
 */
public interface DictImportService {

    DictImportResultVO importCsv(byte[] content, boolean upsert);
}
