package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.DepartmentCreateCmd;
import com.lucidx.system.app.dto.DepartmentUpdateCmd;
import com.lucidx.system.app.dto.OrganizationCreateCmd;
import com.lucidx.system.app.dto.OrganizationUpdateCmd;
import com.lucidx.system.app.dto.PostCreateCmd;
import com.lucidx.system.app.dto.PostUpdateCmd;

public interface OrganizationCommandService {
	long createOrganization(OrganizationCreateCmd cmd);

	void updateOrganization(OrganizationUpdateCmd cmd);

	void deleteOrganization(long id);

	void deleteOrganization(long id, String expectedRevision);

	long createDepartment(DepartmentCreateCmd cmd);

	void updateDepartment(DepartmentUpdateCmd cmd);

	void deleteDepartment(long id);

	void deleteDepartment(long id, String expectedRevision);

	long createPost(PostCreateCmd cmd);

	void updatePost(PostUpdateCmd cmd);

	void deletePost(long id);

	void deletePost(long id, String expectedRevision);
}
