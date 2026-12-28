package com.lucidx.system.domain.gateway;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.lucidx.system.domain.model.entity.DictType;

/**
 * 字典类型持久化端口。
 *
 * <p>实现必须保持全局表语义，不得附加租户条件。</p>
 */
public interface DictTypeGateway {

	/**
	 * 按主键查询字典类型；不存在时返回空。
	 */
	Optional<DictType> findById(long id);

	/**
	 * 按稳定编码查询字典类型；空白编码返回空。
	 */
	Optional<DictType> findByCode(String typeCode);

	/**
	 * 按主键查询并持有排他行锁，供写事务在修改或删除前校验修订令牌。
	 *
	 * <p>即使未提供修订令牌也必须加锁：排他锁与字典项写入使用的共享锁互斥，
	 * 可防止数量检查与删除之间新增字典项。锁必须保持到事务提交。</p>
	 */
	Optional<DictType> findForUpdate(long id);

	/**
	 * 按编码集合以共享锁锁定字典类型，与类型修改或删除使用的排他锁互斥。
	 *
	 * <p>共享锁允许其他字典项写入并行执行，但阻止类型在字典项事务提交前被修改或删除。</p>
	 */
	List<DictType> lockForItems(Set<String> codes);

	/**
	 * 判断类型编码是否已被占用。
	 */
	boolean existsByCode(String typeCode);

	/**
	 * 按关键字和状态过滤字典类型，并按编码升序返回。
	 */
	List<DictType> list(String keyword, String status);

	/**
	 * 插入新类型；编码唯一约束冲突应由实现转换为领域冲突异常。
	 */
	void insert(DictType dictType);

	/**
	 * 更新名称、说明和状态，不得修改编码或系统内置标记。
	 */
	void update(DictType dictType);

	/**
	 * 按主键物理删除类型；不存在时应失败而非静默成功。删除成功后编码可重新创建。
	 */
	void deleteById(long id);
}
