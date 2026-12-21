package com.lucidx.system.app.service.impl;

import java.util.ArrayList;
import java.util.List;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.UserCreateCmd;
import com.lucidx.system.app.dto.UserPasswordCmd;
import com.lucidx.system.app.dto.UserRoleCmd;
import com.lucidx.system.app.dto.UserUpdateCmd;
import com.lucidx.system.app.event.UserAccessChangedEvent;
import com.lucidx.system.app.service.UserCommandService;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.gateway.UserGateway;
import com.lucidx.system.domain.gateway.UserMembershipGateway;
import com.lucidx.system.domain.model.entity.User;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 用户写用例实现。
 *
 * <p>明文口令只在本类停留一次：{@code create} 里立刻 BCrypt，之后整个调用链只有哈希。</p>
 */
@Service
public class UserCommandServiceImpl implements UserCommandService {

	private final UserGateway userGateway;
	private final TenantGateway tenantGateway;
	private final PasswordEncoder passwordEncoder;
	private final ApplicationEventPublisher eventPublisher;
	private final UserMembershipGateway memberships;
	private final com.lucidx.common.datascope.FieldGuard fieldGuard;

	public UserCommandServiceImpl(UserGateway userGateway, TenantGateway tenantGateway,
			PasswordEncoder passwordEncoder, ApplicationEventPublisher eventPublisher,
					UserMembershipGateway memberships,
					com.lucidx.common.datascope.FieldGuard fieldGuard) {
		this.fieldGuard = fieldGuard;
		this.userGateway = userGateway;
		this.tenantGateway = tenantGateway;
		this.passwordEncoder = passwordEncoder;
		this.eventPublisher = eventPublisher;
		this.memberships = memberships;
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:user:create", targetType = "USER", fromResult = true)
	public long create(UserCreateCmd cmd) {
		this.fieldGuard.requireWritable(com.lucidx.system.domain.model.entity.UserFields.CREATE,
			submittedFields(cmd.isEmailProvided(), cmd.isMobileProvided()));
		if (this.userGateway.existsByUsername(cmd.getUsername())) {
			throw new ServiceException(ErrorCode.CONFLICT, "用户名已存在: " + cmd.getUsername());
		}
		User user = User.create(IdGenerator.nextId(), cmd.getUsername(),
			this.passwordEncoder.encode(cmd.getPassword()), cmd.getNickname(),
			cmd.getEmail(), cmd.getMobile());
		this.userGateway.insert(user);
		return user.getId();
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:user:update", targetType = "USER")
	public void update(UserUpdateCmd cmd) {
		this.fieldGuard.requireWritable(com.lucidx.system.domain.model.entity.UserFields.UPDATE,
			submittedFields(cmd.isEmailProvided(), cmd.isMobileProvided()));
		User user = require(cmd.getId());
		String previousStatus = user.getStatus();
		user = user.updateProfile(cmd.getNickname(), cmd.isEmailProvided() ? cmd.getEmail() : user.getEmail(),
			cmd.isMobileProvided() ? cmd.getMobile() : user.getMobile());
		if (cmd.getStatus() != null) {
			user = user.changeStatus(cmd.getStatus());
		}
		this.userGateway.update(user);
		if (cmd.getStatus() != null && !cmd.getStatus().equalsIgnoreCase(previousStatus)) {
			this.tenantGateway.bumpSessionVersion(TenantContextHolder.require().tenantId());
			this.eventPublisher.publishEvent(new UserAccessChangedEvent(user.getId()));
		}
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:user:reset-password", targetType = "USER")
	public void resetPassword(long userId, UserPasswordCmd cmd) {
		User user = require(userId).changePassword(this.passwordEncoder.encode(cmd.getPassword()));
		this.userGateway.update(user);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:user:bind-roles", targetType = "USER")
	public void bindRoles(long userId, UserRoleCmd cmd) {
		require(userId);
		this.userGateway.replaceRoles(userId, cmd.getRoleIds());
		// 权限变了：递增租户会话版本，让该租户所有在途令牌失效（设计 2.4 的唯一手段）
		this.tenantGateway.bumpSessionVersion(TenantContextHolder.require().tenantId());
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:user:delete", targetType = "USER")
	public void delete(long userId) {
		require(userId);
		if (!this.memberships.lockUser(userId)) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "用户已删除或不属于当前租户");
		}
		this.userGateway.deleteById(userId);
		this.tenantGateway.bumpSessionVersion(TenantContextHolder.require().tenantId());
		this.eventPublisher.publishEvent(new UserAccessChangedEvent(userId));
	}

	private java.util.List<String> submittedFields(boolean email, boolean mobile) {
		List<String> fields = new ArrayList<String>();
		if (email) {
			fields.add(com.lucidx.system.domain.model.entity.UserFields.EMAIL.permissionPrefix());
		}
		if (mobile) {
			fields.add(com.lucidx.system.domain.model.entity.UserFields.MOBILE.permissionPrefix());
		}
		return fields;
	}

	private User require(long userId) {
		return this.userGateway.findById(userId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "用户不存在: " + userId));
	}
}
