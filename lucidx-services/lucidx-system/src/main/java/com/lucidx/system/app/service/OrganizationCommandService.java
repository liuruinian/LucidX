package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.*;

public interface OrganizationCommandService {
    long createOrganization(OrganizationCreateCmd cmd);

    void updateOrganization(OrganizationUpdateCmd cmd);

    void deleteOrganization(long id);

    long createDepartment(DepartmentCreateCmd cmd);

    void updateDepartment(DepartmentUpdateCmd cmd);

    void deleteDepartment(long id);

    long createPost(PostCreateCmd cmd);

    void updatePost(PostUpdateCmd cmd);

    void deletePost(long id);
}
