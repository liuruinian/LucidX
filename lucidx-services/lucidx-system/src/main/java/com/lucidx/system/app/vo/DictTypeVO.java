package com.lucidx.system.app.vo;

import java.io.Serializable;

import lombok.Data;

/**
 * 字典类型响应。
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
