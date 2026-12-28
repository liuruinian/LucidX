package com.lucidx.system.app.vo;

import java.io.Serializable;

import lombok.Data;

/**
 * 字典类型响应。
 *
 * <p>包含不透明修订令牌和字典项数量，供树展示与并发校验使用；调用方应原样回传修订令牌。</p>
 */
@Data
public class DictTypeVO implements Serializable {

	private static final long serialVersionUID = 1L;

	private Long id;

	private String revision;

	private String typeCode;

	private String typeName;

	private String description;

	private Boolean systemFlag;

	private String status;

	private Long itemCount;
}
