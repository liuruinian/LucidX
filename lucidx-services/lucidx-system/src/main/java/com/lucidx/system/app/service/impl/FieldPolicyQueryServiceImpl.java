package com.lucidx.system.app.service.impl;

import java.util.List;
import java.util.Set;

import com.lucidx.common.permission.BusinessResources;
import com.lucidx.common.permission.FieldDefinition;
import com.lucidx.common.permission.FieldPolicyResolver;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.system.app.service.FieldPolicyQueryService;
import com.lucidx.system.app.service.support.PolicySubjects;
import com.lucidx.system.domain.model.entity.UserFields;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FieldPolicyQueryServiceImpl implements FieldPolicyQueryService {
	private final PolicySubjects subjects;

	private final List<FieldDefinition> definitions;

	public FieldPolicyQueryServiceImpl(PolicySubjects subjects, List<BusinessResources> businessResources) {
		this.subjects = subjects;
		this.definitions = BusinessResources.register(UserFields.DEFINITIONS, businessResources);
	}

	@Override
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, propagation = Propagation.REQUIRES_NEW)
	public FieldPolicySnapshot snapshot(long tenantId, long userId, long version, String operation) {
		FieldPolicySnapshot.deny(operation);
		return this.subjects.resolve(tenantId, userId, version, operation, FieldPolicySnapshot.class, grants -> {
			List<Set<String>> contributing = grants.forOperation(operation).stream()
				.map(role -> grants.operations().get(role.getId()))
				.toList();
			return FieldPolicyResolver.resolve(tenantId, userId, version, operation, this.definitions, contributing);
		});
	}
}
