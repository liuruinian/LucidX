/**
 * 应用层：用例编排（Command / Query Service）、事务边界、跨领域协作。
 *
 * <p>只依赖 domain 与应用层自己的模型；不出现 MyBatis、Servlet、Feign 类型。
 * 事务在这里开闭，领域对象保持纯内存可测。</p>
 */
package com.lucidx.system.app;
