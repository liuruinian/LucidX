package com.lucidx.system.app.vo;

import java.io.Serializable;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.lucidx.common.permission.FieldAccess;
import com.lucidx.common.permission.FieldPolicyCarrier;
import com.lucidx.common.permission.SensitiveField;
import lombok.Data;
import lombok.ToString;
import org.jspecify.annotations.Nullable;

/**
 * 用户列表/详情响应。
 *
 * <p>没有 {@code passwordHash} 字段——不是靠"记得不填"，而是结构上无处可填。</p>
 */
@Data
public class UserVO implements Serializable, FieldPolicyCarrier {

	private static final long serialVersionUID = 1L;

	private Long id;

	/** 用户列表展示归属，编辑请求不接收租户信息。 */
	private @Nullable String tenantCode;

	private @Nullable String tenantName;

	private String username;

	private String nickname;

	@SensitiveField(value = "email", mask = SensitiveField.Mask.EMAIL)
	@JsonInclude(JsonInclude.Include.NON_NULL)
	@ToString.Exclude
	private String email;

	@SensitiveField(value = "mobile", mask = SensitiveField.Mask.MOBILE)
	@JsonInclude(JsonInclude.Include.NON_NULL)
	@ToString.Exclude
	private String mobile;

	private java.util.Map<String, FieldAccess> fieldAccess = java.util.Map.of();
	/**
	 * ACTIVE / DISABLED
	 */
	private String status;
	/**
	 * 角色主键列表；详情接口才返回
	 */
	private List<Long> roleIds;
	private Long primaryDepartmentId;
	private String primaryDepartmentName;
	private List<String> postNames = List.of();

	@Override
	public java.util.Map<String, FieldAccess> fieldAccess() {
		return this.fieldAccess;
	}
}
