// lucidx-codegen:v1 system:asset
package com.lucidx.system.infrastructure.gateway.impl;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntSupplier;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.LxDataScopeInnerInterceptor;
import com.lucidx.common.dto.PageResult;
import com.lucidx.system.domain.gateway.AssetGateway;
import com.lucidx.system.domain.model.entity.Asset;
import com.lucidx.system.infrastructure.converter.AssetConverter;
import com.lucidx.system.infrastructure.dataobject.AssetDO;
import com.lucidx.system.infrastructure.mapper.AssetMapper;
import org.jspecify.annotations.Nullable;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "lucidx.business.asset.enabled", havingValue = "true")
public class AssetGatewayImpl implements AssetGateway {
	private final AssetMapper mapper;

	// 启用业务域时必须有 SQL 权限拦截器，禁止在关闭数据权限的环境中启动。
	public AssetGatewayImpl(AssetMapper mapper, LxDataScopeInnerInterceptor requiredInterceptor) {
		this.mapper = mapper;
	}

	@Override
	public PageResult<Asset> page(String code, int pageNum, int pageSize, @Nullable String orderBy,
			@Nullable String orderDirection) {
		IPage<AssetDO> page = this.mapper.page(new Page<AssetDO>(pageNum, pageSize), code,
				orderBy == null ? null : orderBy.trim().toLowerCase(Locale.ROOT),
				"DESC".equalsIgnoreCase(orderDirection));
		List<Asset> records = page.getRecords().stream()
			.map(AssetConverter::toDomain)
			.toList();
		return PageResult.of(records, page.getTotal(), pageNum, pageSize);
	}

	@Override
	public Optional<Asset> find(long id) {
		return Optional.ofNullable(this.mapper.find(id))
			.map(AssetConverter::toDomain);
	}

	@Override
	public void insert(Asset value) {
		mutate(() -> this.mapper.insert(AssetConverter.toRow(value), actor()));
	}

	@Override
	public void update(Asset value, Set<String> submitted) {
		mutate(() -> this.mapper.update(AssetConverter.toRow(value), submitted, actor()));
	}

	@Override
	public void delete(long id) {
		mutate(() -> this.mapper.delete(id));
	}

	private void mutate(IntSupplier operation) {
		try {
			if (operation.getAsInt() != 1) {
				throw new ServiceException(ErrorCode.NOT_FOUND);
			}
		}
		catch (DuplicateKeyException conflict) {
			throw new ServiceException(ErrorCode.CONFLICT, "资产编号已存在", conflict);
		}
	}

	private String actor() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication instanceof JwtAuthenticationToken jwt && jwt.isAuthenticated()) {
			return jwt.getToken().getSubject();
		}
		throw new ServiceException(ErrorCode.FORBIDDEN);
	}
}
