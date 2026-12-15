package com.lucidx.system.app.service.impl;

import com.lucidx.api.system.dto.UserAuthSnapshotDTO;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.app.assembler.UserAssembler;
import com.lucidx.system.app.dto.UserPageQuery;
import com.lucidx.system.app.service.UserQueryService;
import com.lucidx.system.app.vo.UserVO;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.model.entity.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class UserQueryServiceImpl implements UserQueryService {

    private final UserGateway userGateway;

    public UserQueryServiceImpl(UserGateway userGateway) {
        this.userGateway = userGateway;
    }

    @Override
    public PageResult<UserVO> page(UserPageQuery query) {
        PageResult<User> result = userGateway.page(query.getKeyword(), query.getStatus(),
                query.getPageNum(), query.getPageSize());
        return PageResult.of(result.records().stream().map(UserAssembler::toVO).toList(),
                result.total(), result.pageNum(), result.pageSize());
    }

    @Override
    public UserVO detail(long userId) {
        UserVO vo = UserAssembler.toVO(require(userId));
        vo.setRoleIds(userGateway.findRoleIds(userId));
        return vo;
    }

    @Override
    public UserAuthSnapshotDTO snapshotForAuthentication(String tenantCode, String username) {
        // 企业编码错与密码错必须区分：这里返回 1002，让 auth 能给出"企业不存在"的提示
        return userGateway.findAuthByTenantCode(tenantCode, username)
                .map(UserAssembler::toAuthSnapshot)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND,
                        "用户不存在: " + tenantCode + "/" + username));
    }

    @Override
    public UserAuthSnapshotDTO snapshotById(long userId) {
        return userGateway.findAuthById(userId)
                .map(UserAssembler::toAuthSnapshot)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "用户不存在: " + userId));
    }

    private User require(long userId) {
        return userGateway.findById(userId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "用户不存在: " + userId));
    }
}
