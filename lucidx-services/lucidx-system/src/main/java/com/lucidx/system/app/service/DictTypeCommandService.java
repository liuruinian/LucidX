package com.lucidx.system.app.service;

import com.lucidx.system.app.dto.DictTypeCreateCmd;
import com.lucidx.system.app.dto.DictTypeUpdateCmd;
import org.jspecify.annotations.Nullable;

/**
 * 字典类型写用例。
 *
 * <p>所有写操作仅允许平台租户执行，并由应用服务维护事务边界。</p>
 */
public interface DictTypeCommandService {

	/**
	 * 创建字典类型并返回新 ID。
	 *
	 * @param cmd 新建参数；编码必须符合规则且全局唯一
	 * @return 新字典类型 ID
	 */
	long create(DictTypeCreateCmd cmd);

	/**
	 * 更新字典类型名称、说明和可选状态，不修改类型编码。
	 *
	 * @param cmd 更新参数；{@code expectedRevision} 非 {@code null} 时校验不透明修订令牌
	 */
	void update(DictTypeUpdateCmd cmd);

	/**
	 * 删除无字典项的非系统内置类型。
	 *
	 * @param id 字典类型 ID
	 */
	void delete(long id);

	/**
	 * 物理删除无字典项的非系统内置类型，并按预期修订令牌执行并发校验。
	 * 删除成功后类型编码可重新创建。
	 *
	 * @param id 字典类型 ID
	 * @param expectedRevision 可选的预期修订令牌；为 {@code null} 时不校验，空字符串会参与比较
	 */
	void delete(long id, @Nullable String expectedRevision);
}
