package com.lucidx.system.app.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.core.util.IdGenerator;
import com.lucidx.common.tenant.TenantContextHolder;
import com.lucidx.system.app.dto.DepartmentCreateCmd;
import com.lucidx.system.app.dto.DepartmentUpdateCmd;
import com.lucidx.system.app.dto.OrganizationCreateCmd;
import com.lucidx.system.app.dto.OrganizationUpdateCmd;
import com.lucidx.system.app.dto.PostCreateCmd;
import com.lucidx.system.app.dto.PostUpdateCmd;
import com.lucidx.system.app.service.OrganizationCommandService;
import com.lucidx.system.domain.ability.DepartmentHierarchy;
import com.lucidx.system.domain.gateway.DepartmentGateway;
import com.lucidx.system.domain.gateway.OrganizationGateway;
import com.lucidx.system.domain.gateway.PostGateway;
import com.lucidx.system.domain.gateway.TenantGateway;
import com.lucidx.system.domain.model.entity.Department;
import com.lucidx.system.domain.model.entity.Organization;
import com.lucidx.system.domain.model.entity.OrganizationReference;
import com.lucidx.system.domain.model.entity.Post;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 部门树修改及成员写入共用组织行锁，校验与落库在同一事务。
 */
@Service
public class OrganizationCommandServiceImpl implements OrganizationCommandService {
	private final OrganizationGateway organizations;
	private final DepartmentGateway departments;
	private final PostGateway posts;
	private final TenantGateway tenants;

	public OrganizationCommandServiceImpl(OrganizationGateway organizations, DepartmentGateway departments,
			PostGateway posts, TenantGateway tenants) {
		this.organizations = organizations;
		this.departments = departments;
		this.posts = posts;
		this.tenants = tenants;
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:organization:create",
			targetType = "ORGANIZATION", fromResult = true)
	public long createOrganization(OrganizationCreateCmd cmd) {
		writable();
		Organization value = Organization.create(IdGenerator.nextId(), cmd.organizationCode(),
				cmd.organizationName(), cmd.sortNo());
		if (this.organizations.existsByCode(value.organizationCode(), null)) {
			conflict("组织编码已存在");
		}
		this.organizations.insert(value);
		return value.id();
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:organization:update", targetType = "ORGANIZATION")
	public void updateOrganization(OrganizationUpdateCmd cmd) {
		writable();
		Organization old = lockOrganization(cmd.id());
		checkRevision(old.revision(), cmd.expectedRevision(), "组织");
		Organization changed = old.update(cmd.organizationName(), cmd.sortNo(), cmd.status());
		if (old.equals(changed)) {
			return;
		}
		this.organizations.update(changed, cmd.expectedRevision());
		if (!old.status().equals(changed.status())) {
			bump();
		}
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:organization:delete", targetType = "ORGANIZATION")
	public void deleteOrganization(long id) {
		deleteOrganization(id, null);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:organization:delete", targetType = "ORGANIZATION")
	public void deleteOrganization(long id, String expectedRevision) {
		writable();
		Organization current = lockOrganization(id);
		checkRevision(current.revision(), expectedRevision, "组织");
		List<OrganizationReference> references = new ArrayList<>(this.departments.organizationReferences(id));
		references.addAll(this.posts.organizationReferences(id));
		rejectReferences(references);
		this.organizations.deleteById(id, expectedRevision);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:department:create", targetType = "DEPARTMENT",
			fromResult = true)
	public long createDepartment(DepartmentCreateCmd cmd) {
		writable();
		Organization organization = lockOrganization(cmd.organizationId());
		active(organization);
		Department value = Department.create(IdGenerator.nextId(), organization.id(), cmd.parentId(),
			cmd.departmentCode(), cmd.departmentName(), cmd.sortNo());
		if (this.departments.existsByCode(organization.id(), value.departmentCode(), null)) {
			conflict("同组织部门编码已存在");
		}
		List<Department> tree = new ArrayList<>(this.departments.listByOrganization(organization.id()));
		tree.add(value);
		DepartmentHierarchy.validate(tree);
		if (!DepartmentHierarchy.activePath(value, DepartmentHierarchy.index(tree))) {
			reject("上级部门已停用");
		}
		this.departments.insert(value);
		return value.id();
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:department:update", targetType = "DEPARTMENT")
	public void updateDepartment(DepartmentUpdateCmd cmd) {
		writable();
		Department beforeLock = department(cmd.id());
		Organization organization = lockOrganization(beforeLock.organizationId());
		Department old = department(cmd.id());
		checkRevision(old.revision(), cmd.expectedRevision(), "部门");
		Department changed = old.update(cmd.parentId(), cmd.departmentName(), cmd.sortNo(), cmd.status());
		if (old.equals(changed)) {
			return;
		}
		List<Department> tree = this.departments.listByOrganization(organization.id()).stream()
			.map(node -> node.id().equals(changed.id()) ? changed : node).toList();
		DepartmentHierarchy.validate(tree);
		boolean functional = !Objects.equals(old.parentId(), changed.parentId()) || !old.status()
				.equals(changed.status());
		if (functional && changed.active()) {
			active(organization);
			if (!DepartmentHierarchy.activePath(changed, DepartmentHierarchy.index(tree))) {
				reject("上级部门已停用");
			}
		}
		this.departments.update(changed, cmd.expectedRevision());
		if (functional) {
			bump();
		}
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:department:delete", targetType = "DEPARTMENT")
	public void deleteDepartment(long id) {
		deleteDepartment(id, null);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:department:delete", targetType = "DEPARTMENT")
	public void deleteDepartment(long id, String expectedRevision) {
		writable();
		Department value = department(id);
		checkRevision(value.revision(), expectedRevision, "部门");
		lockOrganization(value.organizationId());
		department(id);
		rejectReferences(this.departments.references(id));
		this.departments.deleteById(id, expectedRevision);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:post:create", targetType = "POST", fromResult = true)
	public long createPost(PostCreateCmd cmd) {
		writable();
		Organization organization = lockOrganization(cmd.organizationId());
		active(organization);
		Post value = Post.create(IdGenerator.nextId(), organization.id(), cmd.postCode(), cmd.postName(), cmd.sortNo());
		if (this.posts.existsByCode(organization.id(), value.postCode(), null)) {
			conflict("同组织岗位编码已存在");
		}
		this.posts.insert(value);
		return value.id();
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:post:update", targetType = "POST")
	public void updatePost(PostUpdateCmd cmd) {
		writable();
		Post beforeLock = post(cmd.id());
		Organization organization = lockOrganization(beforeLock.organizationId());
		Post old = post(cmd.id());
		checkRevision(old.revision(), cmd.expectedRevision(), "岗位");
		Post changed = old.update(cmd.postName(), cmd.sortNo(), cmd.status());
		if (old.equals(changed)) {
			return;
		}
		if (!old.active() && changed.active()) {
			active(organization);
		}
		this.posts.update(changed, cmd.expectedRevision());
		if (!old.status().equals(changed.status())) {
			bump();
		}
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:post:delete", targetType = "POST")
	public void deletePost(long id) {
		deletePost(id, null);
	}

	@Override
	@Transactional
	@com.lucidx.common.audit.Audited(operation = "system:post:delete", targetType = "POST")
	public void deletePost(long id, String expectedRevision) {
		writable();
		Post value = post(id);
		checkRevision(value.revision(), expectedRevision, "岗位");
		lockOrganization(value.organizationId());
		post(id);
		rejectReferences(this.posts.references(id));
		this.posts.deleteById(id, expectedRevision);
	}

	private Organization lockOrganization(long id) {
		return this.organizations.lockById(id).orElseThrow(() -> missing("组织"));
	}

	private Department department(long id) {
		return this.departments.findById(id).orElseThrow(() -> missing("部门"));
	}

	private Post post(long id) {
		return this.posts.findById(id).orElseThrow(() -> missing("岗位"));
	}

	private ServiceException missing(String kind) {
		return new ServiceException(ErrorCode.NOT_FOUND, kind + "不存在或不属于当前租户");
	}

	private void active(Organization organization) {
		if (!organization.active()) {
			reject("所属组织已停用");
		}
	}

	private void bump() {
		this.tenants.bumpSessionVersion(TenantContextHolder.require().tenantId());
	}

	private void conflict(String message) {
		throw new ServiceException(ErrorCode.CONFLICT, message);
	}

	private void checkRevision(String current, String expected, String kind) {
		if (expected != null && (current == null || !expected.equals(current))) {
			throw new ServiceException(ErrorCode.CONFLICT, kind + "已被其他操作修改，请刷新后重试");
		}
	}

	private void reject(String message) {
		throw new ServiceException(ErrorCode.OPERATION_REJECTED, message);
	}

	private void rejectReferences(List<OrganizationReference> references) {
		if (!references.isEmpty()) {
			reject("存在引用，请先处理：" + references.stream()
			.map(value -> value.kind() + " " + value.name() + "（" + value.id() + "）")
			.collect(Collectors.joining("、")));
		}
	}

	private void writable() {
		if (TenantContextHolder.require().platformWide()) {
			throw new ServiceException(ErrorCode.CROSS_TENANT_DENIED, "平台全租户视图只读，请先代入目标租户");
		}
	}
}
