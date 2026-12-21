package com.lucidx.system.app.vo;

import java.io.Serializable;

import lombok.Data;

/**
 * 绑定候选用户 VO。
 */
@Data
public class BindUserVO implements Serializable {

	private static final long serialVersionUID = 1L;

	private Long id;

	private String username;

	private String nickname;
}
