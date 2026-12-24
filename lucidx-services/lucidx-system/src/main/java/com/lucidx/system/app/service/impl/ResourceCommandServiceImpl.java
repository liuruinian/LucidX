package com.lucidx.system.app.service.impl;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.system.app.dto.ResourceCreateCmd;
import com.lucidx.system.app.dto.ResourceUpdateCmd;
import com.lucidx.system.app.service.ResourceCommandService;
import com.lucidx.system.app.service.support.ResourceRules;
import com.lucidx.system.domain.gateway.ResourceGateway;
import com.lucidx.system.domain.model.entity.Resource;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 资源树写用例实现。
 */
@Service
public class ResourceCommandServiceImpl implements ResourceCommandService {

	private final ResourceGateway resourceGateway;

	public ResourceCommandServiceImpl(ResourceGateway resourceGateway) {
		this.resourceGateway = resourceGateway;
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:menu:create", targetType = "MENU", fromResult = true)
	public long create(ResourceCreateCmd cmd) {
		if (cmd.getParentId() != 0L) {
			Resource parent = this.resourceGateway.findByIdForUpdate(cmd.getParentId())
				.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND,
					"父节点不存在: " + cmd.getParentId()));
			if (!parent.isDir() && !parent.isMenu()) {
				throw new ServiceException(ErrorCode.OPERATION_REJECTED,
					"只有目录或菜单下可以挂子节点，当前父节点类型为 " + parent.getResourceType());
			}
		}
		if (this.resourceGateway.existsByCode(cmd.getResourceCode())) {
			throw new ServiceException(ErrorCode.CONFLICT, "资源编码已存在: " + cmd.getResourceCode());
		}
		Resource resource = Resource.create(IdGenerator.nextId(), cmd.getParentId(),
			cmd.getResourceType(), cmd.getScope(), cmd.getResourceCode(), cmd.getResourceName(),
			cmd.getPerms(), cmd.getRoutePath(), cmd.getComponent(), cmd.getIcon(),
			cmd.getSortNo(), cmd.getVisible(), cmd.getHttpMethod(), cmd.getApiPattern());
		ResourceRules.validatePageTarget(resource);
		this.resourceGateway.insert(resource);
		return resource.getId();
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:menu:update", targetType = "MENU")
	public void update(ResourceUpdateCmd cmd) {
		Resource current = requireForUpdate(cmd.getId());
		long expectedRevision = revision(cmd.getExpectedRevision(), current.revision());
		Resource resource = current.update(cmd.getResourceName(), cmd.getPerms(),
			cmd.getRoutePath(), cmd.getComponent(), cmd.getIcon(), cmd.getSortNo(),
			cmd.getVisible(), cmd.getHttpMethod(), cmd.getApiPattern(), cmd.getStatus());
		ResourceRules.validatePageTarget(resource);
		this.resourceGateway.update(resource, expectedRevision);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:menu:delete", targetType = "MENU")
	public void delete(long resourceId, String expectedRevision) {
		Resource current = requireForUpdate(resourceId);
		long revision = revision(expectedRevision, current.revision());
		if (this.resourceGateway.countChildren(resourceId) > 0) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED, "存在子节点，不能直接删除: " + resourceId);
		}
		if (this.resourceGateway.countRoleReferences(resourceId) > 0) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED,
				"资源已被角色授权引用，请先回收授权再删除: " + resourceId);
		}
		if (this.resourceGateway.countPackageReferences(resourceId) > 0) {
			throw new ServiceException(ErrorCode.OPERATION_REJECTED,
				"资源已被产品包引用，请先从产品包移除再删除: " + resourceId);
		}
		this.resourceGateway.deleteById(resourceId, revision);
	}

	private Resource requireForUpdate(long resourceId) {
		return this.resourceGateway.findByIdForUpdate(resourceId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "资源不存在: " + resourceId));
	}

	private static long revision(String expected, long current) {
		if (expected == null || expected.isBlank()) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "资源版本不能为空");
		}
		try {
			long value = Long.parseLong(expected.trim());
			if (value < 0) {
				throw new NumberFormatException("negative revision");
			}
			return value;
		}
		catch (NumberFormatException invalid) {
			throw new ServiceException(ErrorCode.PARAM_INVALID, "资源版本无效");
		}
	}

	private Resource require(long resourceId) {
		return this.resourceGateway.findById(resourceId)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND, "资源不存在: " + resourceId));
	}
}
