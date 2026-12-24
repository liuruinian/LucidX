package com.lucidx.system.app.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import lombok.Data;

/**
 * 修改资源节点入参。
 *
 * <p>不含 {@code resourceCode} / {@code resourceType} / {@code scope}：
 * 编码被生成器与代码里的 {@code @PreAuthorize} 引用；类型与范围变了等于换了一个资源，
 * 属于删除重建而不是编辑。</p>
 */
@Data
public class ResourceUpdateCmd {

	@NotNull(message = "资源主键不能为空")
	private Long id;

	@NotBlank(message = "资源名称不能为空")
	@Size(max = 128, message = "资源名称不超过 128 字符")
	private String resourceName;

	@Size(max = 128, message = "权限标识不超过 128 字符")
	private String perms;

	private String routePath;

	private String component;

	private String icon;

	private Integer sortNo;

	private Boolean visible;

	private String httpMethod;

	private String apiPattern;

	@Pattern(regexp = "(?i)ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
	private String status;

	@NotBlank(message = "资源版本不能为空")
	private String expectedRevision;
}
