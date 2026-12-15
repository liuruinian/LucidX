/**
 * 领域层：实体、值对象、领域服务与 {@code *Gateway} 接口（端口）。
 *
 * <p>这是唯一值得写纯单元测试的地方：不依赖 Spring，也不依赖数据库。
 * 持久化实现放在 infrastructure，通过 Gateway 接口反向依赖进来（依赖倒置）。</p>
 */
package com.lucidx.system.domain;
