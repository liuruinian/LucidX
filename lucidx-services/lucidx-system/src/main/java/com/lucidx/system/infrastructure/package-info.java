/**
 * 基础设施层：持久化（DO / Mapper / Gateway 实现）、安全过滤器、外部客户端、配置装配。
 *
 * <p>可以依赖 domain 与框架；但 domain 不得反依赖这里的具体类型——
 * 领域只认 Gateway 接口，换存储实现时改的是这一层。</p>
 */
package com.lucidx.system.infrastructure;
