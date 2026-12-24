package com.lucidx.system.infrastructure.gateway.impl;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.PostGateway;
import com.lucidx.system.domain.model.entity.OrganizationReference;
import com.lucidx.system.domain.model.entity.Post;
import com.lucidx.system.infrastructure.dataobject.PostDO;
import com.lucidx.system.infrastructure.mapper.PostMapper;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

@Component
public class PostGatewayImpl implements PostGateway {
	private final PostMapper mapper;

	public PostGatewayImpl(PostMapper mapper) {
		this.mapper = mapper;
	}

	@Override
	public Optional<Post> findById(long id) {
		return Optional.ofNullable(this.mapper.selectById(id)).map(this::domain);
	}

	@Override
	public PageResult<Post> page(Long organizationId, String keyword, String status, int pageNum, int pageSize) {
		Page<PostDO> result = this.mapper.selectPage(new Page<PostDO>(pageNum, pageSize), Wrappers.<PostDO>lambdaQuery()
			.eq(organizationId != null, PostDO::getOrganizationId, organizationId)
			.and(keyword != null && !keyword.isBlank(), query -> query
				.apply("lower(post_code) like lower({0})", "%" + keyword + "%")
				.or().apply("lower(post_name) like lower({0})", "%" + keyword + "%"))
			.eq(status != null && !status.isBlank(), PostDO::getStatus, status)
			.orderByAsc(PostDO::getSortNo, PostDO::getId));
		return PageResult.of(result.getRecords().stream().map(this::domain).toList(), result.getTotal(),
				pageNum, pageSize);
	}

	@Override
	public List<Post> listAll() {
		return this.mapper.selectList(Wrappers.<PostDO>lambdaQuery().orderByAsc(PostDO::getSortNo, PostDO::getId))
			.stream().map(this::domain).toList();
	}

	@Override
	public List<Post> findByIds(Collection<Long> ids) {
		if (ids == null || ids.isEmpty()) {
			return List.of();
		}
		return this.mapper.selectList(Wrappers.<PostDO>lambdaQuery().in(PostDO::getId, ids))
				.stream().map(this::domain).toList();
	}

	@Override
	public boolean existsByCode(long organizationId, String code, Long excludeId) {
		return this.mapper.exists(Wrappers.<PostDO>lambdaQuery().eq(PostDO::getOrganizationId, organizationId)
			.apply("lower(post_code) = lower({0})", code).ne(excludeId != null, PostDO::getId, excludeId));
	}

	@Override
	public void insert(Post value) {
		PostDO data = new PostDO();
		data.setId(value.id());
		data.setOrganizationId(value.organizationId());
		data.setPostCode(value.postCode());
		data.setPostName(value.postName());
		data.setSortNo(value.sortNo());
		data.setStatus(value.status());
		try {
			this.mapper.insert(data);
		}
		catch (DuplicateKeyException error) {
			throw new ServiceException(ErrorCode.CONFLICT, "同组织岗位编码已存在", error);
		}
	}

	@Override
	public void update(Post value, String expectedRevision) {
		int rows = this.mapper.update(new PostDO(), Wrappers.<PostDO>lambdaUpdate().eq(PostDO::getId, value.id())
			.apply(expectedRevision != null, "updated_at = {0}::timestamptz", expectedRevision)
			.set(PostDO::getPostName, value.postName()).set(PostDO::getSortNo, value.sortNo())
				.set(PostDO::getStatus, value.status()));
		requireChanged(rows);
	}

	@Override
	public void deleteById(long id, String expectedRevision) {
		int rows = this.mapper.delete(Wrappers.<PostDO>lambdaQuery().eq(PostDO::getId, id)
			.apply(expectedRevision != null, "updated_at = {0}::timestamptz", expectedRevision));
		requireChanged(rows);
	}

	@Override
	public List<OrganizationReference> organizationReferences(long id) {
		return this.mapper.organizationReferences(id);
	}

	@Override
	public List<OrganizationReference> references(long id) {
		return this.mapper.userReferences(id);
	}

	private Post domain(PostDO data) {
		return new Post(data.getId(), data.getOrganizationId(), data.getPostCode(), data.getPostName(),
				data.getSortNo(), data.getStatus(), data.getUpdatedAt());
	}

	private void requireChanged(int rows) {
		if (rows == 0) {
			throw new ServiceException(ErrorCode.NOT_FOUND, "岗位不存在或不属于当前租户");
		}
	}
}
