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
import com.lucidx.system.domain.gateway.UserMembershipGateway;
import com.lucidx.system.domain.model.entity.UserMembershipSummary;
import com.lucidx.system.domain.model.entity.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 用户读用例实现。
 */
@Service
@Transactional(readOnly = true)
public class UserQueryServiceImpl implements UserQueryService {

    private final UserGateway userGateway;
    private final UserMembershipGateway memberships;
    private final com.lucidx.system.app.service.UserFieldService fields;

    public UserQueryServiceImpl(UserGateway userGateway, UserMembershipGateway memberships,
                                com.lucidx.system.app.service.UserFieldService fields) {
        this.fields = fields;
        this.userGateway = userGateway;
        this.memberships = memberships;
    }

    @Override
    public PageResult<UserVO> page(UserPageQuery query) {
        PageResult<User> result = userGateway.page(query.getKeyword(), query.getStatus(),
                query.getPageNum(), query.getPageSize());
        var summaries = memberships.summaries(result.records().stream().map(User::getId).toList());
        List<UserVO> records = result.records().stream().map(UserAssembler::toVO).toList();
        var metadata = fields.readMetadata();
        records.forEach(value -> {
            applyMembership(value, summaries.getOrDefault(value.getId(), UserMembershipSummary.empty()));
            fields.project(value, metadata);
        });
        return PageResult.of(records, result.total(), result.pageNum(), result.pageSize());
    }

    @Override
    public UserVO detail(long userId) {
        UserVO vo = UserAssembler.toVO(require(userId));
        vo.setRoleIds(userGateway.findRoleIds(userId));
        applyMembership(vo, memberships.summaries(List.of(userId)).getOrDefault(userId, UserMembershipSummary.empty()));
        fields.project(vo, fields.readMetadata());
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

    private void applyMembership(UserVO vo, UserMembershipSummary summary) {
        vo.setPrimaryDepartmentId(summary.primaryDepartmentId());
        vo.setPrimaryDepartmentName(summary.primaryDepartmentName());
        vo.setPostNames(summary.postNames());
    }

    private User require(long userId) {
        return userGateway.findById(userId)
                .orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "用户不存在: " + userId));
    }
}
