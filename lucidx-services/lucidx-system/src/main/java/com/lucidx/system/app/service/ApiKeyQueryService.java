package com.lucidx.system.app.service;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.dto.ApiKeyPageQuery;
import com.lucidx.system.app.vo.ApiKeyAuthorizationVO;
import com.lucidx.system.app.vo.ApiKeyCredentialVO;
import com.lucidx.system.app.vo.ApiKeyVO;
import com.lucidx.system.app.vo.BindUserVO;

import java.util.List;

/**
 * API-Key 读用例。
 */
public interface ApiKeyQueryService {

    PageResult<ApiKeyVO> page(ApiKeyPageQuery query);

    ApiKeyVO detail(long id);

    ApiKeyCredentialVO credential(long id);

    ApiKeyAuthorizationVO authorization(long id);

    List<BindUserVO> bindableUsers(String keyword);
}
