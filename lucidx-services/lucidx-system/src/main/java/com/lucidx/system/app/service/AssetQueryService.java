// lucidx-codegen:v1 system:asset
package com.lucidx.system.app.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.lucidx.common.core.ErrorCode;
import com.lucidx.common.core.ServiceException;
import com.lucidx.common.datascope.FieldGuard;
import com.lucidx.common.dto.PageResult;
import com.lucidx.common.permission.FieldPolicySnapshot;
import com.lucidx.system.app.dto.AssetPageQuery;
import com.lucidx.system.app.vo.AssetVO;
import com.lucidx.system.domain.gateway.AssetGateway;
import com.lucidx.system.domain.model.entity.Asset;
import com.lucidx.system.domain.model.entity.AssetFields;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 资产读用例。
 *
 * <p>查询结果在返回前应用字段权限投影；隐藏值不会进入 VO，序列化时由 {@code @JsonInclude} 排除空字段。</p>
 */
@Service
@Transactional(readOnly = true)
@ConditionalOnProperty(name = "lucidx.business.asset.enabled", havingValue = "true")
public class AssetQueryService {
	private final AssetGateway gateway;

	private final FieldGuard fields;

	public AssetQueryService(AssetGateway gateway, FieldGuard fields) {
		this.gateway = gateway;
		this.fields = fields;
	}

	/**
	 * 分页查询资产，并按字段权限投影响应。
	 */
	public PageResult<AssetVO> page(AssetPageQuery query) {
		PageResult<Asset> page = this.gateway.page(query.getCode(), query.getPageNum(), query.getPageSize(),
				query.getOrderBy(), query.getOrderDirection());
		FieldPolicySnapshot policy = this.fields.policy("system:asset:list");
		List<AssetVO> records = page.records().stream()
			.map(row -> project(row, policy))
			.toList();
		return PageResult.of(records, page.total(), page.pageNum(), page.pageSize());
	}

	/**
	 * 查询资产详情，记录不存在时返回业务错误。
	 */
	public AssetVO detail(long id) {
		Asset row = this.gateway.find(id)
			.orElseThrow(() -> new ServiceException(ErrorCode.NOT_FOUND));
		return project(row, this.fields.policy("system:asset:list"));
	}

	private AssetVO project(Asset row, FieldPolicySnapshot policy) {
		Map<String, Object> values = new LinkedHashMap<>();
		values.put("email", row.email());
		Map<String, Object> visible = this.fields.project(values, AssetFields.DEFINITIONS, policy);
		return new AssetVO(
			row.id(),
			row.code(),
			row.name(),
			row.quantity(),
			row.enabled(),
			(String) visible.get("email")
		);
	}
}
