package com.lucidx.system.domain.gateway;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.model.entity.OrganizationReference;
import com.lucidx.system.domain.model.entity.Post;

public interface PostGateway {
	Optional<Post> findById(long id);

	PageResult<Post> page(Long organizationId, String keyword, String status, int pageNum, int pageSize);

	List<Post> listAll();

	List<Post> findByIds(Collection<Long> ids);

	boolean existsByCode(long organizationId, String code, Long excludeId);

	void insert(Post post);

	void update(Post post, String expectedRevision);

	void deleteById(long id, String expectedRevision);

	List<OrganizationReference> organizationReferences(long organizationId);

	List<OrganizationReference> references(long postId);
}
